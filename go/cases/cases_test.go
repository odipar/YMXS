package cases

import (
	"bytes"
	"encoding/binary"
	"os"
	"os/exec"
	"path/filepath"
	"slices"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/internal/text"
)

// made is a YM5! or YM6! dump that is built here, so that a test shows what
// is in each input file (doc/ym.md 2.1 to 2.4).
type made struct {
	format     string
	attributes uint32
	hz         uint16
	loop       uint32
	extra      []byte
	samples    [][]byte
	name       string // in ISO 8859-1
	author     string
	comment    string
	frames     [][16]byte
}

func (m made) bytes() []byte {
	out := []byte(m.format + "LeOnArD!")
	out = binary.BigEndian.AppendUint32(out, uint32(len(m.frames)))
	out = binary.BigEndian.AppendUint32(out, m.attributes)
	out = binary.BigEndian.AppendUint16(out, uint16(len(m.samples)))
	out = binary.BigEndian.AppendUint32(out, 2000000)
	out = binary.BigEndian.AppendUint16(out, m.hz)
	out = binary.BigEndian.AppendUint32(out, m.loop)
	out = binary.BigEndian.AppendUint16(out, uint16(len(m.extra)))
	out = append(out, m.extra...)
	for _, one := range m.samples {
		out = binary.BigEndian.AppendUint32(out, uint32(len(one)))
		out = append(out, one...)
	}
	for _, one := range []string{m.name, m.author, m.comment} {
		out = append(append(out, one...), 0)
	}
	if m.attributes&1 != 0 {
		for r := range 16 {
			for _, frame := range m.frames {
				out = append(out, frame[r])
			}
		}
	} else {
		for _, frame := range m.frames {
			out = append(out, frame[:]...)
		}
	}
	return append(out, "End!"...)
}

// frames returns count frames with the tone of voice A at volume 15. They
// have no noise, and leave out the write of R13. R0 is different in each.
func frames(count int) [][16]byte {
	out := make([][16]byte, count)
	for f := range out {
		out[f][0], out[f][7], out[f][8], out[f][13] = byte(100+f), 0x38, 15, 0xFF
	}
	return out
}

// The kinds of effect in a slot of a YM6! dump (doc/ym.md 4.2).
const (
	square = iota
	recording
	sinus
	buzzer
)

// slot sets effect slot 0 or 1 of a frame: its kind and voice, prescaler
// selector 1, its count, and its data, which is in the volume register of the
// voice.
func slot(frame *[16]byte, number, kind, voice, count, data int) {
	code, selector, port := 1, 6, 14
	if number == 1 {
		code, selector, port = 3, 8, 15
	}
	frame[8+voice] = frame[8+voice]&0xE0 | byte(data)
	frame[code] = frame[code]&0x0F | byte(kind<<6|(voice+1)<<4)
	frame[selector] = frame[selector]&0x1F | 1<<5
	frame[port] = byte(count)
}

// ym3 returns a YM3 dump: the format, the values of each of the fourteen
// registers in turn, and for YM3b the loop frame, least significant byte first
// (doc/ym.md 2.6).
func ym3(format string, count int, loop uint32) []byte {
	out := []byte(format)
	for r := range 14 {
		for _, frame := range frames(count) {
			out = append(out, frame[r])
		}
	}
	if format == "YM3b" {
		out = binary.LittleEndian.AppendUint32(out, loop)
	}
	return out
}

// stored returns an LHA archive of level 0 with the dump in it, not
// compressed (doc/ym.md 2.5).
func stored(dump []byte) []byte {
	return declaring(dump, uint32(len(dump)))
}

func declaring(dump []byte, unpacked uint32) []byte {
	return member("-lh0-", dump, unpacked)
}

// member returns an LHA archive of level 0 with the packed data in it, and
// this method and unpacked size in its header. The CRC-16 in the header is
// that of the packed data, so it is right where the data is not compressed.
func member(method string, dump []byte, unpacked uint32) []byte {
	crc := uint16(0)
	for _, one := range dump {
		crc ^= uint16(one)
		for range 8 {
			low := crc & 1
			crc = crc>>1 ^ low*0xA001
		}
	}
	header := []byte(method)
	header = binary.LittleEndian.AppendUint32(header, uint32(len(dump)))
	header = binary.LittleEndian.AppendUint32(header, unpacked)
	header = append(header, 0, 0, 0, 0, 0x20, 0, 4)
	header = binary.LittleEndian.AppendUint16(append(header, "a.ym"...), crc)
	return append(append([]byte{byte(len(header)), sum(header)}, header...), dump...)
}

func sum(header []byte) byte {
	var out byte
	for _, one := range header {
		out += one
	}
	return out
}

// with returns the data with these bytes in place of those from at on.
func with(data []byte, at int, bytes ...byte) []byte {
	out := slices.Clone(data)
	copy(out[at:], bytes)
	return out
}

// inputs returns every file of input/ by its name.
func inputs(t *testing.T) map[string][]byte {
	t.Helper()
	plain := func(count int, loop uint32) made {
		return made{format: "YM6!", hz: 50, loop: loop, name: "a tune",
			author: "a composer", frames: frames(count)}
	}
	effects := func(count int, loop uint32, samples [][]byte,
		set func(f [][16]byte)) []byte {
		one := plain(count, loop)
		one.samples = samples
		set(one.frames)
		return one.bytes()
	}
	long := make([]byte, 200)
	for at := range long {
		long[at] = byte(at%16) << 4
	}
	every := make([]byte, 256)
	for at := range every {
		every[at] = byte(at)
	}

	five := made{format: "YM5!", attributes: 5, hz: 100, loop: 2,
		extra: []byte{1, 2, 3, 4}, samples: [][]byte{{0xF1, 0x05, 0x0A, 0x0F}},
		name: "five", author: "by hand", comment: "a comment", frames: frames(6)}
	slot(&five.frames[1], 0, square, 0, 100, 12)
	slot(&five.frames[2], 0, square, 0, 100, 12)
	slot(&five.frames[3], 1, recording, 1, 255, 0)

	texts := plain(2, 0)
	texts.name, texts.author = "  a \"q\" \\ \x01 tune ", " \xe9t\xe9  "

	six := plain(8, 3).bytes()
	sampled := plain(2, 0)
	sampled.samples = [][]byte{{0x40, 0x80}}
	archive := stored(ym3("YM3!", 4, 0))
	packed, err := os.ReadFile("../../src/test/resources/packed.ym")
	if err != nil {
		t.Fatal(err)
	}

	return map[string][]byte{
		"ym3.ym":          ym3("YM3!", 4, 0),
		"ym3b.ym":         ym3("YM3b", 4, 2),
		"ym3b-loop-4.ym":  ym3("YM3b", 4, 4),
		"ym5.ym":          five.bytes(),
		"ym6.ym":          six,
		"ym6-loop-7.ym":   plain(8, 7).bytes(),
		"ym6-loop-8.ym":   plain(8, 8).bytes(),
		"ym6-loop-9.ym":   plain(8, 9).bytes(),
		"ym6-loop-max.ym": plain(8, 1<<32-1).bytes(),
		"ym6-one.ym":      plain(1, 0).bytes(),
		"ym6-texts.ym":    texts.bytes(),

		"ym3-lh0.ym":  archive,
		"ym3b-lh0.ym": stored(ym3("YM3b", 4, 2)),
		"ym5-lh0.ym":  stored(five.bytes()),
		"ym6-lh0.ym":  stored(six),
		"ym5-lh5.ym":  packed,

		"ym6-square.ym": effects(12, 8, nil, func(f [][16]byte) {
			for at, count := range []int{0, 0, 100, 100, 0, 100, 100, 120, 120, 120, 130, 130} {
				if count > 0 {
					slot(&f[at], 0, square, 0, count, 12)
				}
			}
		}),
		"ym6-buzzer.ym": effects(6, 0, nil, func(f [][16]byte) {
			for at := 1; at < 4; at++ {
				slot(&f[at], 1, buzzer, 2, 80, 14)
			}
			slot(&f[4], 1, buzzer, 2, 80, 8)
		}),
		"ym6-recordings.ym": effects(6, 0, [][]byte{{0x00, 0x40, 0xF0, 0x80}, {0x7F, 0x3F}},
			func(f [][16]byte) {
				slot(&f[1], 1, recording, 1, 100, 0)
				slot(&f[3], 0, recording, 2, 100, 1)
			}),
		// The second sample has each byte of linear sound once (doc/ym.md 2.2).
		"ym6-linear.ym": effects(6, 0, [][]byte{{0, 64, 128, 192, 255}, every},
			func(f [][16]byte) {
				slot(&f[1], 1, recording, 1, 100, 0)
				slot(&f[2], 0, recording, 2, 100, 1)
			}),
		"ym6-preempted.ym": effects(10, 0, [][]byte{long}, func(f [][16]byte) {
			for at := 1; at < 10; at++ {
				slot(&f[at], 0, square, 0, 100, 12)
			}
			slot(&f[2], 1, recording, 0, 255, 0)
		}),
		"ym6-cut.ym": effects(8, 4, [][]byte{long}, func(f [][16]byte) {
			slot(&f[2], 1, recording, 1, 255, 0)
		}),
		// a recording that runs across the last row, and is cut at row 0
		"ym6-cut-at-end.ym": effects(8, 0, [][]byte{long}, func(f [][16]byte) {
			slot(&f[6], 1, recording, 0, 255, 0)
		}),
		// the second recording starts on the voice of the first one
		"ym6-two-recordings.ym": effects(8, 0, [][]byte{long, long[:100]}, func(f [][16]byte) {
			slot(&f[1], 0, recording, 0, 255, 0)
			slot(&f[3], 1, recording, 0, 255, 1)
		}),
		// a square wave on the voice of a recording, beside a sinus
		"ym6-square-and-sinus.ym": effects(8, 0, [][]byte{long}, func(f [][16]byte) {
			slot(&f[1], 1, recording, 0, 255, 0)
			slot(&f[3], 0, square, 0, 100, 12)
			slot(&f[3], 1, sinus, 1, 100, 3)
		}),
		"ym6-one-voice.ym": effects(4, 0, nil, func(f [][16]byte) {
			slot(&f[1], 0, square, 0, 100, 12)
			slot(&f[1], 1, square, 0, 80, 12)
		}),
		"ym6-unread.ym": effects(4, 4, nil, func(f [][16]byte) {
			slot(&f[0], 0, sinus, 0, 100, 3)
			slot(&f[1], 0, sinus, 0, 100, 3)
			slot(&f[2], 1, recording, 1, 100, 5)
		}),
		// Voice B is silent at frames 0, 2 and 9 by its volume and at frame 4
		// by R7, and has the same period at 3 and 5. A recording mutes voice C
		// at frame 6. The noise is on from frame 7. Voice A is silent at the
		// repeat row, and has a square of level 0 at frame 9 (doc/ym.md 6.6).
		"ym6-silent.ym": effects(12, 8, [][]byte{{0x40, 0x70}}, func(f [][16]byte) {
			for at, b := range []byte{0, 10, 0, 16, 10, 10, 10, 10, 10, 0, 10, 10} {
				f[at][2], f[at][4], f[at][6] = byte(50+at), byte(70+at), byte(at)
				f[at][9], f[at][10] = b, 10
			}
			f[4][7], f[5][2] = 0x3A, f[3][2]
			for at := 7; at < 12; at++ {
				f[at][7] = 0x30
			}
			f[8][8] = 0
			slot(&f[6], 1, recording, 2, 100, 0)
			slot(&f[9], 0, square, 0, 100, 0)
		}),

		"empty.ym":           {},
		"text.ym":            []byte("not a dump"),
		"high-byte.ym":       []byte("\xffYM6"),
		"no-check-string.ym": with(six, 4, 'X'),
		"short-header.ym":    six[:20],
		"short-extra.ym":     with(six, 32, 0xFF, 0xFF),
		"short-sample.ym":    with(sampled.bytes(), 34, 0, 0, 0x03, 0xE8),
		"open-string.ym":     six[:38],
		"no-frames.ym":       with(six, 12, 0, 0, 0, 0),
		"many-frames.ym":     with(six, 12, 0xFF, 0xFF, 0xFF, 0xFF),
		"frames-1048577.ym":  with(six, 12, 0x00, 0x10, 0x00, 0x01),
		"no-rate.ym":         with(six, 26, 0, 0),
		"short-frames.ym":    six[:len(six)-32],
		"ym3-part-frame.ym":  ym3("YM3!", 4, 0)[:4+55],
		"ym3b-no-frame.ym":   []byte("YM3b\x00\x00\x00\x00"),
		"lh0-truncated.ym":   archive[:len(archive)-1],
		"lh0-short-size.ym":  declaring(ym3("YM3!", 4, 0), 4+14*4+1),
		"lh0-negative.ym":    declaring(ym3("YM3!", 4, 0), 1<<32-1),
		"lh0-header.ym":      archive[:22],
		"lh0-checksum.ym":    with(archive, 1, archive[1]+1),
		"lh1.ym":             with(archive, 1, archive[1]+1, '-', 'l', 'h', '1'),
		"lh0-level-1.ym":     with(archive, 20, 1),
		"lh0-text.ym":        stored([]byte("not a dump")),
		// one bit of the packed data is another one
		"lh5-wrong-crc.ym": with(packed, 101, packed[101]^1),
		// the packed data ends after 20 bytes, in a code table
		"lh5-cut-table.ym": with(with(packed[:int(packed[0])+2+20], 7, 20, 0, 0, 0), 1,
			sum(with(packed[2:int(packed[0])+2], 5, 20, 0, 0, 0))),
		"lh-method.ym": member("-lh\xe9-", nil, 0),
		// 1,000,000 Hz, the clock of a CPC
		"ym6-clock.ym": with(six, 22, 0x00, 0x0F, 0x42, 0x40),
		// a block of 0 codes whose code lengths are all 0
		"lh5-no-codes.ym": member("-lh5-", []byte{0, 0, 0, 0, 0x1F, 0xD0, 0}, 1000),
		"lh5-most.ym":     member("-lh5-", []byte{0, 0, 0, 0, 0x1F, 0xD0, 0}, 1<<31-1),
		// the first code table has 31 lengths, and at most 19 are allowed
		"lh5-table.ym": with(packed, int(packed[0])+4, 0xFF),
		// the size field is 1,000 bytes, and the file has 153
		"lh5-short-size.ym": with(with(packed, 11, 0xE8, 0x03), 1, packed[1]-153+0xE8+0x03),
	}
}

// Every file of input/ is equal to the dump that is built here. A file that
// is not there yet is written, and the test fails, so that it is added to the
// commit.
func TestTheInputsAreTheDumpsBuiltHere(t *testing.T) {
	want := inputs(t)
	for name, data := range want {
		path := filepath.Join("input", name)
		got, err := os.ReadFile(path)
		if os.IsNotExist(err) {
			if err := os.WriteFile(path, data, 0o644); err != nil {
				t.Fatal(err)
			}
			t.Errorf("%s was missing, and is written now", path)
		} else if err != nil || !bytes.Equal(got, data) {
			t.Errorf("%s differs from the dump built here: %v", path, err)
		}
	}
	used := map[string]bool{}
	for _, one := range entries() {
		used[one.Input] = true
	}
	for _, name := range names(t, "input") {
		if want[name] == nil || !used[name] {
			t.Errorf("input/%s is a dump built here: %v, and an input of a case: %v", name,
				want[name] != nil, used[name])
		}
	}
}

func names(t *testing.T, folder string) []string {
	t.Helper()
	files, err := os.ReadDir(folder)
	if err != nil {
		t.Fatal(err)
	}
	var out []string
	for _, one := range files {
		out = append(out, one.Name())
	}
	return out
}

// built builds ym-to-ymxs for one test, and returns its path.
func built(t *testing.T) string {
	t.Helper()
	out := filepath.Join(t.TempDir(), "ym-to-ymxs.exe")
	if said, err := exec.Command("go", "build", "-o", out, "../cmd/ym-to-ymxs").
		CombinedOutput(); err != nil {
		t.Fatalf("%v: %s", err, said)
	}
	return out
}

// Every file of output/ is a tune without errors, and the output of some
// case. A file that is not there yet is written, and the test fails. Read it
// before you commit it.
func TestEveryOutputIsATuneOfACase(t *testing.T) {
	used := map[string]bool{}
	tool := ""
	for _, one := range entries() {
		if one.Output == "" || strings.HasPrefix(one.Output, "help:") {
			continue
		}
		used[one.Output] = true
		path := filepath.Join("output", one.Output)
		written, err := os.ReadFile(path)
		if os.IsNotExist(err) {
			if tool == "" {
				tool = built(t)
			}
			input, err := os.ReadFile(filepath.Join("input", one.Input))
			if err != nil {
				t.Fatal(err)
			}
			got, err := Case{Args: one.Args, Input: input}.Run(tool)
			if err != nil {
				t.Fatal(err)
			}
			if err := os.WriteFile(path, got.Output, 0o644); err != nil {
				t.Fatal(err)
			}
			t.Errorf("%s was missing, and is written now: %s", path, got.Report)
			continue
		} else if err != nil {
			t.Fatal(err)
		}
		multi, err := text.Read(string(written))
		if err != nil {
			t.Errorf("%s: %v", path, err)
			continue
		}
		for _, tune := range multi.Tunes {
			for _, line := range check.Tune(tune) {
				t.Errorf("%s: %s", path, line)
			}
		}
	}
	for _, name := range names(t, "output") {
		if !used[name] {
			t.Errorf("output/%s is the output of no case", name)
		}
	}
}

// Every case has a name that no other case has. A case with an error has no
// output, and a report of one line (doc/tools.md 3.6).
func TestACaseIsWhole(t *testing.T) {
	seen := map[string]bool{}
	for _, one := range All() {
		if one.Name == "" || seen[one.Name] {
			t.Errorf("two cases are named %q", one.Name)
		}
		seen[one.Name] = true
		if one.Exit != 0 && (len(one.Output) > 0 ||
			!strings.HasPrefix(one.Report, "ym-to-ymxs: ")) {
			t.Errorf("%s: exit %d with %d bytes of output and the report %q", one.Name,
				one.Exit, len(one.Output), one.Report)
		}
		if one.Exit == 0 && len(one.Output) == 0 {
			t.Errorf("%s: exit 0 with no output", one.Name)
		}
	}
	if len(seen) < 60 {
		t.Errorf("%d cases; the check is asleep", len(seen))
	}
}

func TestTheToolPassesEveryCase(t *testing.T) {
	lines, err := Check(built(t))
	if err != nil {
		t.Fatal(err)
	}
	for _, line := range lines {
		t.Error(line)
	}
}

// Compare returns a line for a different exit code, output or report, and a
// command that does not start is an error.
func TestADifferenceIsALine(t *testing.T) {
	one := Case{Name: "one", Exit: 0, Output: []byte("a\nb\n"), Report: "said"}
	same := Result{Exit: 0, Output: []byte("a\nb\n"), Report: []byte("said\n")}
	if lines := one.Compare(same); len(lines) != 0 {
		t.Errorf("the same result has the lines %q", lines)
	}
	got := one.Compare(Result{Exit: 1, Output: []byte("a\nc\n"), Report: []byte("said")})
	want := []string{"one: exit 1, and the case has 0",
		`one: the output differs at line 2: "c\n", and the case has "b\n"`,
		`one: the report differs at line 1: "said", and the case has "said\n"`}
	if !slices.Equal(got, want) {
		t.Errorf("the lines are %q", got)
	}
	if _, err := Check(filepath.Join(t.TempDir(), "absent")); err == nil {
		t.Error("a command that is absent passes")
	}
}
