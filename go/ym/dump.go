// Package ym converts a register dump, YM3!, YM3b, YM5! or YM6!, to a tune
// (doc/ym.md). This file reads the dump as it is in the file.
//
// A YM5 or YM6 dump has a header, extra data, digidrum samples, three strings
// and then the frames. The frames are stored by register or by frame, and in
// both cases the result is by register. A YM3 dump has only the frames, by
// register. In YM3b the loop frame follows them.
//
// Most dumps come in an archive, which Unpack unpacks first.
package ym

import (
	"encoding/binary"
	"fmt"
	"strings"
	"unicode/utf8"

	"github.com/odipar/ymxs/go/ymxs"
)

// Registers is the number of registers of a frame, R0 to R15.
const Registers = 16

// Clock is the master clock of the sound chip in an ST, in Hz.
const Clock = 2_000_000

// ym3Registers is the number of registers in a frame of a YM3 dump, R0 to
// R13. ym3Hz is its rate, which is not in the file.
const (
	ym3Registers = 14
	ym3Hz        = 50
)

// DrumsAre4Bit is attribute bit 2: a sample has its level in the low four
// bits of a byte.
const DrumsAre4Bit = 4

// Song is a dump. Values[r][frame] is register r, all 16 of them: the two I/O
// ports have the timer counts of the effects.
type Song struct {
	Format    string   // YM3!, YM3b, YM5! or YM6!
	Frames    int      // the number of frames
	Clock     int64    // the master clock of the sound chip in Hz
	PlayerHz  int      // the frames a second
	LoopFrame int64    // the frame to repeat to
	Attribute int64    // the flags of the header
	Drums     [][]byte // the digidrum samples, as stored
	Name      string   // the name of the tune
	Author    string   // the author of the tune
	Comment   string   // the comment, with a line feed at the end of each line
	Values    [][]byte // the values of each register, one a frame
}

// Unreadable is the error of a dump that cannot be read.
type Unreadable struct {
	Said string
}

func (u *Unreadable) Error() string {
	return u.Said
}

func unreadable(said string, args ...any) error {
	return &Unreadable{Said: fmt.Sprintf(said, args...)}
}

type dump struct {
	data []byte
	at   int
}

// Read returns the dump in the data. The error is an Unreadable where it is
// not a dump of these four formats, or is damaged.
func Read(data []byte) (Song, error) {
	if IsArchive(data) {
		out, err := Unpack(data)
		if err != nil {
			return Song{}, unreadable("this is an archive with a dump inside, and it"+
				" does not unpack: %s", err.Error())
		}
		data = out
	}
	d := &dump{data: data}
	return d.run()
}

func (d *dump) run() (Song, error) {
	format, err := d.ascii(4)
	if err != nil {
		return Song{}, err
	}
	if format == "YM3!" || format == "YM3b" {
		return d.ym3(format)
	}
	if format != "YM6!" && format != "YM5!" {
		return Song{}, unreadable("not a YM3!, YM3b, YM5! or YM6! dump: it opens with"+
			" \"%s\"", format)
	}
	check, err := d.ascii(8)
	if err != nil {
		return Song{}, err
	}
	if check != "LeOnArD!" {
		return Song{}, unreadable("the check string after %s is not there", format)
	}
	frames, err := d.u32()
	if err != nil {
		return Song{}, err
	}
	attributes, err := d.u32()
	if err != nil {
		return Song{}, err
	}
	digidrums, err := d.u16()
	if err != nil {
		return Song{}, err
	}
	clock, err := d.u32()
	if err != nil {
		return Song{}, err
	}
	playerHz, err := d.u16()
	if err != nil {
		return Song{}, err
	}
	loopFrame, err := d.u32()
	if err != nil {
		return Song{}, err
	}
	extra, err := d.u16()
	if err != nil {
		return Song{}, err
	}
	if err := d.skip(extra, "the extra data"); err != nil {
		return Song{}, err
	}
	drums := make([][]byte, digidrums)
	for i := 0; i < digidrums; i++ {
		size, err := d.u32()
		if err != nil {
			return Song{}, err
		}
		if size < 0 || size > int64(len(d.data)-d.at) {
			return Song{}, unreadable("digidrum %d declares %d bytes and the file is"+
				" shorter than that", i, size)
		}
		drums[i] = make([]byte, size)
		copy(drums[i], d.data[d.at:])
		d.at += int(size)
	}
	name, err := d.string()
	if err != nil {
		return Song{}, err
	}
	author, err := d.string()
	if err != nil {
		return Song{}, err
	}
	comment, err := d.string()
	if err != nil {
		return Song{}, err
	}
	comment = strings.ReplaceAll(strings.ReplaceAll(comment, "\r\n", "\n"), "\r", "\n")
	if frames <= 0 || frames > ymxs.MostRows {
		return Song{}, unreadable("a frame count of %d", frames)
	}
	if playerHz <= 0 {
		return Song{}, unreadable("a player frequency of %d Hz", playerHz)
	}
	count := int(frames)
	var values [][]byte
	if attributes&1 != 0 {
		values, err = d.vectors(count)
	} else {
		values, err = d.records(count)
	}
	if err != nil {
		return Song{}, err
	}
	return Song{Format: format, Frames: count, Clock: clock, PlayerHz: playerHz,
		LoopFrame: loopFrame, Attribute: attributes, Drums: drums, Name: name,
		Author: author, Comment: comment, Values: values}, nil
}

// ym3 reads a YM3 dump (ym.md 2.6). Its effect slots are off in every frame,
// because R14 and R15 are 0. The name and author are empty.
func (d *dump) ym3(format string) (Song, error) {
	trailing := 0
	if format == "YM3b" {
		trailing = 4
	}
	rest := len(d.data) - d.at - trailing
	if rest <= 0 || rest%ym3Registers != 0 {
		return Song{}, unreadable("the frames of a %s dump are %d bytes, and a frame is"+
			" %d bytes", format, max(rest, 0), ym3Registers)
	}
	frames := rest / ym3Registers
	if frames > ymxs.MostRows {
		return Song{}, unreadable("a frame count of %d", frames)
	}
	values := make([][]byte, Registers)
	for r := 0; r < Registers; r++ {
		values[r] = make([]byte, frames)
		if r < ym3Registers {
			copy(values[r], d.data[d.at:])
			d.at += frames
		}
	}
	loopFrame := int64(0)
	if trailing > 0 { // least significant byte first (ym.md 1.1)
		loopFrame = int64(binary.LittleEndian.Uint32(d.data[d.at:]))
	}
	return Song{Format: format, Frames: frames, Clock: Clock, PlayerHz: ym3Hz,
		LoopFrame: loopFrame, Attribute: 1, // bit 0: stored by register
		Drums: [][]byte{}, Values: values}, nil
}

// vectors reads frames that are stored by register.
func (d *dump) vectors(frames int) ([][]byte, error) {
	if err := d.need(int64(frames)*Registers, "the frames"); err != nil {
		return nil, err
	}
	values := make([][]byte, Registers)
	for r := 0; r < Registers; r++ {
		values[r] = make([]byte, frames)
		copy(values[r], d.data[d.at:])
		d.at += frames
	}
	return values, nil
}

// records reads frames that are stored by frame, 16 bytes each.
func (d *dump) records(frames int) ([][]byte, error) {
	if err := d.need(int64(frames)*Registers, "the frames"); err != nil {
		return nil, err
	}
	values := make([][]byte, Registers)
	for r := 0; r < Registers; r++ {
		values[r] = make([]byte, frames)
	}
	for frame := 0; frame < frames; frame++ {
		for r := 0; r < Registers; r++ {
			values[r][frame] = d.data[d.at]
			d.at++
		}
	}
	return values, nil
}

func (d *dump) need(bytes int64, what string) error {
	if bytes > int64(len(d.data)-d.at) {
		return unreadable("%s declares %d bytes and %d are left", what, bytes,
			len(d.data)-d.at)
	}
	return nil
}

func (d *dump) skip(bytes int, what string) error {
	if bytes < 0 {
		return unreadable("a size of %d for %s", bytes, what)
	}
	if err := d.need(int64(bytes), what); err != nil {
		return err
	}
	d.at += bytes
	return nil
}

func (d *dump) ascii(bytes int) (string, error) {
	if err := d.need(int64(bytes), "a header field"); err != nil {
		return "", err
	}
	out := ascii(d.data[d.at : d.at+bytes])
	d.at += bytes
	return out, nil
}

// ascii returns the bytes as a text, with a byte above 127 as U+FFFD (ym.md
// 3).
func ascii(data []byte) string {
	runes := make([]rune, len(data))
	for i, b := range data {
		runes[i] = rune(b)
		if b > 127 {
			runes[i] = utf8.RuneError
		}
	}
	return string(runes)
}

// string reads a text of the header, which ends with a zero byte. A byte is
// one character.
func (d *dump) string() (string, error) {
	end := d.at
	for end < len(d.data) && d.data[end] != 0 {
		end++
	}
	if end == len(d.data) {
		return "", unreadable("a header string with no zero after it")
	}
	runes := make([]rune, end-d.at)
	for i, b := range d.data[d.at:end] {
		runes[i] = rune(b)
	}
	d.at = end + 1
	return string(runes), nil
}

func (d *dump) u16() (int, error) {
	if err := d.need(2, "a header field"); err != nil {
		return 0, err
	}
	value := int(d.data[d.at])<<8 | int(d.data[d.at+1])
	d.at += 2
	return value, nil
}

func (d *dump) u32() (int64, error) {
	high, err := d.u16()
	if err != nil {
		return 0, err
	}
	low, err := d.u16()
	if err != nil {
		return 0, err
	}
	return int64(high)<<16 | int64(low), nil
}
