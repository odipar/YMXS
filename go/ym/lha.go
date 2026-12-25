package ym

import (
	"errors"
	"fmt"
)

// This file unpacks an LHA archive in memory, since most .ym files are packed
// (doc/ym.md 2.5).
//
// It is a port of the LZH depacker of the ST-Sound library by Arnaud Carré.
// That is based on LZH code by Haruhiko Okumura (1991) and Kerwin F. Medina
// (1996).
//
// It reads a header of level 0, and checks its checksum and that of the
// unpacked file. It supports the methods -lh5-, and -lh0- for a file that is
// not compressed. Only the first file in the archive is unpacked.

const (
	bufsize   = 4096
	bitbufsiz = 16
	dicbit    = 13 // -lh5-
	dicsiz    = 1 << dicbit
	maxmatch  = 256
	threshold = 3
	nc        = 255 + maxmatch + 2 - threshold
	cbit      = 9
	np        = dicbit + 1
	nt        = 16 + 3
	pbit      = 4
	tbit      = 5
	npt       = nt // the larger of nt and np
)

type lha struct {
	source     []byte
	sourceAt   int
	sourceLeft int

	bitbuf    int
	subbitbuf int
	bitcount  int
	pending   int
	pendingAt int
	dry       int // the bytes read past the end
	window    [bufsize]byte

	left      [2*nc - 1]int
	right     [2*nc - 1]int
	cLen      [nc]byte
	ptLen     [npt]byte
	blocksize int
	cTable    [4096]int
	ptTable   [256]int

	matchLeft int
	matchAt   int
}

// IsArchive reports whether this is an LHA archive, of any method.
func IsArchive(data []byte) bool {
	return len(data) >= 22 && data[0] != 0 &&
		data[2] == '-' && data[3] == 'l' && data[4] == 'h' && data[6] == '-'
}

// errTruncated is the error of a file that ends before its unpacked size, and
// errTable that of a code table that is not valid (ym.md 3.1).
var (
	errTruncated = errors.New("LHA member is truncated")
	errTable     = errors.New("LHA code table is damaged")
)

// mostBytes is the most bytes of an unpacked dump (ym.md 2.5).
const mostBytes = 1 << 26

// Unpack returns the first file of the archive, unpacked. The error has the
// reason where the archive is damaged or has another method.
func Unpack(archive []byte) ([]byte, error) {
	if !IsArchive(archive) {
		return nil, errors.New("not an LHA archive")
	}
	headerSize := int(archive[0])
	dataAt := headerSize + 2
	if dataAt > len(archive) {
		return nil, errors.New("LHA header extends beyond the file")
	}
	level := int(archive[20])
	if level != 0 {
		return nil, fmt.Errorf("LHA header level %d; YM archives use level 0", level)
	}
	sum := 0
	for i := 2; i < dataAt; i++ {
		sum += int(archive[i])
	}
	if sum&0xFF != int(archive[1]) {
		return nil, errors.New("LHA header checksum mismatch")
	}

	compressedSize := little32(archive, 7)
	originalSize := little32(archive, 11)
	if compressedSize < 0 || compressedSize > len(archive)-dataAt {
		return nil, errTruncated
	}
	if originalSize < 0 {
		return nil, errors.New("LHA member claims a negative size")
	}
	if originalSize > mostBytes {
		return nil, fmt.Errorf("LHA member unpacks to %d bytes, and a dump has at most %d",
			originalSize, mostBytes)
	}

	var data []byte
	switch method := ascii(archive[2:7]); method {
	case "-lh0-": // not compressed
		// the bytes are copied, so a size above the rest of the archive means
		// that a part is missing (ym.md 2.5)
		if originalSize > len(archive)-dataAt {
			return nil, errTruncated
		}
		data = make([]byte, originalSize)
		copy(data, archive[dataAt:])
	case "-lh5-":
		l := &lha{source: archive, sourceAt: dataAt, sourceLeft: compressedSize}
		var err error
		if data, err = l.inflate(originalSize); err != nil {
			return nil, err
		}
	default:
		return nil, fmt.Errorf("unsupported LHA method %s", method)
	}
	// the CRC comes after the name, and a header can end before it
	if at := 22 + int(archive[21]); at <= headerSize &&
		crc16(data) != int(archive[at])|int(archive[at+1])<<8 {
		return nil, errors.New("LHA member has a wrong CRC")
	}
	return data, nil
}

// crc16 returns the CRC-16 of the data, with the polynomial 0xA001 and the
// start value 0.
func crc16(data []byte) int {
	crc := 0
	for _, one := range data {
		crc ^= int(one)
		for range 8 {
			low := crc & 1
			crc = crc>>1 ^ low*0xA001
		}
	}
	return crc
}

func little32(data []byte, at int) int {
	return int(int32(uint32(data[at]) | uint32(data[at+1])<<8 |
		uint32(data[at+2])<<16 | uint32(data[at+3])<<24))
}

// -------------------------------------------------------------- inflate

// inflate unpacks the file. The result grows in steps, since the size is a
// field of the archive, and in a damaged one it can be 64 MB.
func (l *lha) inflate(originalSize int) ([]byte, error) {
	var result []byte
	slice := make([]byte, dicsiz)
	l.pending = 0
	l.initGetbits()
	l.blocksize = 0
	l.matchLeft = 0

	for len(result) < originalSize {
		n := min(originalSize-len(result), dicsiz)
		if err := l.decode(n, slice); err != nil {
			return nil, err
		}
		// The bit buffer reads two bytes ahead, so only a third byte past the
		// end is a byte that a code needed.
		if l.dry > bitbufsiz/8 {
			return nil, errTruncated
		}
		result = append(result, slice[:n]...)
	}
	return result, nil
}

// damaged returns the error of a code table that is not valid. Past the end of
// the file every bit reads as 0, so there the file is too short (ym.md 3.1).
func (l *lha) damaged() error {
	if l.dry > bitbufsiz/8 {
		return errTruncated
	}
	return errTable
}

// -------------------------------------------------------------- bit I/O

func (l *lha) fillbuf(n int) {
	l.bitbuf = (l.bitbuf << n) & 0xFFFF
	for n > l.bitcount {
		n -= l.bitcount
		l.bitbuf |= (l.subbitbuf << n) & 0xFFFF
		if l.pending == 0 {
			l.pendingAt = 0
			l.pending = l.sourceLeft
			if l.pending > bufsize-32 {
				l.pending = bufsize - 32
			}
			if l.pending > 0 {
				copy(l.window[:l.pending], l.source[l.sourceAt:])
				l.sourceAt += l.pending
				l.sourceLeft -= l.pending
			}
		}
		if l.pending > 0 {
			l.pending--
			l.subbitbuf = int(l.window[l.pendingAt])
			l.pendingAt++
		} else {
			l.subbitbuf = 0 // inflate checks this
			l.dry++
		}
		l.bitcount = 8
	}
	l.bitcount -= n
	l.bitbuf |= (l.subbitbuf >> l.bitcount) & 0xFFFF
	l.bitbuf &= 0xFFFF
}

func (l *lha) getbits(n int) int {
	bits := (l.bitbuf >> (bitbufsiz - n)) & 0xFFFF
	l.fillbuf(n)
	return bits
}

func (l *lha) initGetbits() {
	l.bitbuf = 0
	l.subbitbuf = 0
	l.bitcount = 0
	l.fillbuf(bitbufsiz)
}

// ----------------------------------------------- Huffman table build

// makeTable builds the table for a code from the lengths of its symbols. In a
// valid archive the codes fill the 16-bit code space exactly, or all lengths
// are 0. Any other lengths are an error, as they would write outside the
// table.
func (l *lha) makeTable(nchar int, bitlen []byte, tablebits int, table []int) error {
	var count [17]int
	var weight [17]int
	var start [18]int

	for i := 0; i < nchar; i++ {
		count[bitlen[i]]++
	}
	start[1] = 0
	for i := 1; i <= 16; i++ {
		start[i+1] = start[i] + (count[i] << (16 - i))
	}
	if start[17] != 0 && start[17] != 1<<16 {
		return l.damaged()
	}

	jutbits := 16 - tablebits
	for i := 1; i <= tablebits; i++ {
		start[i] >>= jutbits
		weight[i] = 1 << (tablebits - i)
	}
	for i := tablebits + 1; i <= 16; i++ {
		weight[i] = 1 << (16 - i)
	}

	at := (start[tablebits+1] >> jutbits) & 0xFFFF
	end := 1 << tablebits
	for at < end {
		table[at] = 0
		at++
	}

	avail := nchar
	mask := 1 << (15 - tablebits)
	for ch := 0; ch < nchar; ch++ {
		length := int(bitlen[ch])
		if length == 0 {
			continue
		}
		nextcode := start[length] + weight[length]
		if length <= tablebits {
			for i := start[length]; i < nextcode; i++ {
				table[i] = ch
			}
		} else {
			// A code longer than the index of the table continues in a tree,
			// in left and right. array is the array of the current node.
			code := start[length]
			array := 0 // 0 table, 1 left, 2 right
			index := code >> jutbits
			for bits := length - tablebits; bits != 0; bits-- {
				var node int
				switch array {
				case 0:
					node = table[index]
				case 1:
					node = l.left[index]
				default:
					node = l.right[index]
				}
				if node == 0 {
					l.left[avail] = 0
					l.right[avail] = 0
					node = avail
					avail++
					switch array {
					case 0:
						table[index] = node
					case 1:
						l.left[index] = node
					default:
						l.right[index] = node
					}
				}
				if code&mask != 0 {
					array = 2
				} else {
					array = 1
				}
				index = node
				code <<= 1
			}
			switch array {
			case 0:
				table[index] = ch
			case 1:
				l.left[index] = ch
			default:
				l.right[index] = ch
			}
		}
		start[length] = nextcode
	}
	return nil
}

// ------------------------------------------------- Huffman decoding

func (l *lha) readPtLen(nn, nbit, special int) error {
	n := l.getbits(nbit)
	if n > nn {
		return l.damaged()
	}
	if n == 0 {
		c := l.getbits(nbit)
		if c >= nn {
			return l.damaged()
		}
		for i := 0; i < nn; i++ {
			l.ptLen[i] = 0
		}
		for i := 0; i < 256; i++ {
			l.ptTable[i] = c
		}
		return nil
	}
	i := 0
	for i < n {
		c := l.bitbuf >> (bitbufsiz - 3)
		if c == 7 {
			mask := 1 << (bitbufsiz - 4)
			for mask&l.bitbuf != 0 {
				mask >>= 1
				c++
			}
		}
		if c > 16 {
			return l.damaged()
		}
		if c < 7 {
			l.fillbuf(3)
		} else {
			l.fillbuf(c - 3)
		}
		l.ptLen[i] = byte(c)
		i++
		if i == special {
			skip := l.getbits(2)
			for skip > 0 {
				skip--
				l.ptLen[i] = 0
				i++
			}
		}
	}
	for i < nn {
		l.ptLen[i] = 0
		i++
	}
	return l.makeTable(nn, l.ptLen[:], 8, l.ptTable[:])
}

func (l *lha) readCLen() error {
	n := l.getbits(cbit)
	if n > nc {
		return l.damaged()
	}
	if n == 0 {
		c := l.getbits(cbit)
		if c >= nc {
			return l.damaged()
		}
		for i := 0; i < nc; i++ {
			l.cLen[i] = 0
		}
		for i := 0; i < 4096; i++ {
			l.cTable[i] = c
		}
		return nil
	}
	i := 0
	for i < n {
		c := l.ptTable[(l.bitbuf>>(bitbufsiz-8))&0xFF]
		if c >= nt {
			mask := 1 << (bitbufsiz - 9)
			for c >= nt {
				if l.bitbuf&mask != 0 {
					c = l.right[c]
				} else {
					c = l.left[c]
				}
				mask >>= 1
			}
		}
		l.fillbuf(int(l.ptLen[c]))
		if c <= 2 {
			switch c {
			case 0:
				c = 1
			case 1:
				c = l.getbits(4) + 3
			default:
				c = l.getbits(cbit) + 20
			}
			if c > nc-i {
				return l.damaged()
			}
			for c > 0 {
				c--
				l.cLen[i] = 0
				i++
			}
		} else {
			l.cLen[i] = byte(c - 2)
			i++
		}
	}
	for i < nc {
		l.cLen[i] = 0
		i++
	}
	return l.makeTable(nc, l.cLen[:], 12, l.cTable[:])
}

func (l *lha) decodeC() (int, error) {
	if l.blocksize == 0 {
		l.blocksize = l.getbits(16)
		if l.blocksize == 0 {
			return 0, l.damaged()
		}
		if err := l.readPtLen(nt, tbit, 3); err != nil {
			return 0, err
		}
		if err := l.readCLen(); err != nil {
			return 0, err
		}
		if err := l.readPtLen(np, pbit, -1); err != nil {
			return 0, err
		}
	}
	l.blocksize--
	j := l.cTable[(l.bitbuf>>(bitbufsiz-12))&0xFFF]
	if j >= nc {
		mask := 1 << (bitbufsiz - 13)
		for j >= nc {
			if l.bitbuf&mask != 0 {
				j = l.right[j]
			} else {
				j = l.left[j]
			}
			mask >>= 1
		}
	}
	l.fillbuf(int(l.cLen[j]))
	return j, nil
}

func (l *lha) decodeP() int {
	j := l.ptTable[(l.bitbuf>>(bitbufsiz-8))&0xFF]
	if j >= np {
		mask := 1 << (bitbufsiz - 9)
		for j >= np {
			if l.bitbuf&mask != 0 {
				j = l.right[j]
			} else {
				j = l.left[j]
			}
			mask >>= 1
		}
	}
	l.fillbuf(int(l.ptLen[j]))
	if j != 0 {
		j = (1 << (j - 1)) + l.getbits(j-1)
	}
	return j
}

// decode unpacks at most one dictionary of bytes. A match can continue in the
// next call.
func (l *lha) decode(count int, buffer []byte) error {
	at := 0
	for l.matchLeft > 0 {
		l.matchLeft--
		buffer[at] = buffer[l.matchAt]
		l.matchAt = (l.matchAt + 1) & (dicsiz - 1)
		at++
		if at == count {
			return nil
		}
	}
	l.matchLeft = 0
	for {
		c, err := l.decodeC()
		if err != nil {
			return err
		}
		if c <= 255 {
			buffer[at] = byte(c)
			at++
			if at == count {
				return nil
			}
		} else {
			l.matchLeft = c - (255 + 1 - threshold)
			l.matchAt = (at - l.decodeP() - 1) & (dicsiz - 1)
			for l.matchLeft > 0 {
				l.matchLeft--
				buffer[at] = buffer[l.matchAt]
				l.matchAt = (l.matchAt + 1) & (dicsiz - 1)
				at++
				if at == count {
					return nil
				}
			}
		}
	}
}
