package ym_test

import (
	"encoding/binary"
	"errors"
	"fmt"
	"math"
	"os"
	"slices"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/ym"
	"github.com/odipar/ymxs/go/ymxs"
)

// The packed dump of the test resources converts to the tune in
// doc/tunes/circus.json.
func TestAPackedDumpReadsToTheTuneTheDocumentsRecord(t *testing.T) {
	packed, err := os.ReadFile("../../src/test/resources/packed.ym")
	if err != nil {
		t.Fatal(err)
	}
	if !ym.IsArchive(packed) {
		t.Fatal("the test resource is not an archive")
	}
	song, err := ym.Read(packed)
	if err != nil {
		t.Fatal(err)
	}
	if song.Format != "YM5!" || song.Name != "Circus Attractions #2" {
		t.Fatalf("the dump reads as %s %q", song.Format, song.Name)
	}
	said, err := os.ReadFile("../../doc/tunes/circus.json")
	if err != nil {
		t.Fatal(err)
	}
	tune := ym.Of(song, "ym-to-ymxs")
	written := text.Write(ymxs.NewMulti(tune))
	if written != string(said) {
		t.Errorf("the reading is not the tune the documents record:\n%s", written)
	}
}

// The end of an archive with zeros in place of its bytes, as after a download
// that was broken off, can have a block of 0 codes (ym.md 3.1).
func TestABlockOfNoCodesIsAnErrorOfTheArchive(t *testing.T) {
	packed, err := os.ReadFile("../../src/test/resources/packed.ym")
	if err != nil {
		t.Fatal(err)
	}
	clear(packed[len(packed)-42:])
	if _, err := ym.Unpack(packed); err == nil || err.Error() != "LHA code table is damaged" {
		t.Errorf("the archive unpacks with the error %v", err)
	}
}

// Each error of Read is an Unreadable, also that of a string without an end.
func TestAStringWithoutAnEndIsUnreadable(t *testing.T) {
	dump := ym5(make([][16]byte, 1))
	_, err := ym.Read(dump[:36]) // the header, and two bytes of the name
	var no *ym.Unreadable
	if !errors.As(err, &no) || no.Said != "a header string with no zero after it" {
		t.Errorf("the error is %v", err)
	}
}

func TestWhatIsNotADumpIsRefused(t *testing.T) {
	for _, said := range []string{"", "nope", "YM4!LeOnArD!"} {
		if _, err := ym.Read([]byte(said)); err == nil {
			t.Errorf("%q reads as a dump", said)
		}
	}
}

// ym5 returns a YM5! dump with these frames, stored by frame.
func ym5(frames [][16]byte) []byte {
	out := []byte("YM5!LeOnArD!")
	out = binary.BigEndian.AppendUint32(out, uint32(len(frames)))
	out = binary.BigEndian.AppendUint32(out, 0) // stored by frame
	out = binary.BigEndian.AppendUint16(out, 0) // no sample
	out = binary.BigEndian.AppendUint32(out, 2000000)
	out = binary.BigEndian.AppendUint16(out, 50)
	out = binary.BigEndian.AppendUint32(out, 0) // the loop frame
	out = binary.BigEndian.AppendUint16(out, 0) // no extra data
	out = append(out, "a square\x00by hand\x00\x00"...)
	for _, frame := range frames {
		out = append(out, frame[:]...)
	}
	return append(out, "End!"...)
}

// The tune of a dump has no transformations. Every start leaves the mapping
// as it is, which is the identity for every register, so no timer has a
// mapping (tools.md 9.1, ym.md 7.4). Here a YM5! dump has a square wave,
// whose start selects its source by number.
func TestEveryStartOfADumpLeavesTheIdentity(t *testing.T) {
	var square [16]byte
	square[1] = 0x10 // the first slot on voice A
	square[6] = 3 << 5
	square[7] = 0x3E
	square[8] = 13
	square[14] = 60
	song, err := ym.Read(ym5([][16]byte{square, square}))
	if err != nil {
		t.Fatal(err)
	}
	tune := ym.Of(song, "ym-to-ymxs")
	start, ok := tune.Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	if !ok {
		t.Fatalf("frame 0 reads as %#v", tune.Table.Rows[0].Operations)
	}
	if len(start.Change.Mapping) != 0 || start.Source != 1 || len(tune.Sources) != 1 {
		t.Errorf("the start of source %d of %d maps through %v", start.Source,
			len(tune.Sources), start.Change.Mapping)
	}
	if len(tune.Transformations) != 0 {
		t.Errorf("the tune maps through %v", tune.Transformations)
	}
	written := text.Write(ymxs.NewMulti(tune))
	for _, each := range []string{`"version": 15,`, `"transformations": [],`} {
		if !strings.Contains(written, each) {
			t.Errorf("the tune has no %s:\n%s", each, written)
		}
	}
	if strings.Contains(written, `"mapping"`) {
		t.Errorf("the tune has a mapping:\n%s", written)
	}
	if _, err := text.Read(written); err != nil {
		t.Errorf("the tune reads back: %v", err)
	}
}

// recorded returns the values of recording 0 of a dump with this sample and
// these attributes (ym.md 2.1, 5.1).
func recorded(attributes int64, sample []byte) []int {
	song := ym.Song{Format: "YM6!", Frames: 1, PlayerHz: 50, Attribute: attributes,
		Drums: [][]byte{sample}}
	for range ym.Registers {
		song.Values = append(song.Values, []byte{0})
	}
	// slot 1 is a recording on voice B, and R9 has the number of the sample
	song.Values[3][0], song.Values[8][0], song.Values[15][0] = 1<<6|2<<4, 1<<5, 100
	var out []int
	for _, row := range ym.Of(song, "a test").Sources[0].Table.Rows {
		out = append(out, row[0])
	}
	return out
}

// nearest returns the level whose amplitude is nearest to a byte of linear
// sound, which is its amplitude (ym.md 2.2). That of level 0 is 0, and that of
// level L is 255 * 2^((L - 15) / 2).
func nearest(value int) int {
	level, least := 0, float64(value)
	for one := 1; one <= 15; one++ {
		amplitude := 255 * math.Pow(2, float64(one-15)/2)
		if distance := math.Abs(amplitude - float64(value)); distance < least {
			level, least = one, distance
		}
	}
	return level
}

// Each of the 256 bytes becomes its level: the nearest one, or the low four
// bits where attribute bit 2 is set (ym.md 2.2).
func TestEveryByteOfASampleBecomesItsLevel(t *testing.T) {
	sample := make([]byte, 256)
	var linear, levels []int
	for value := range sample {
		sample[value] = byte(value)
		linear = append(linear, nearest(value))
		levels = append(levels, value&15)
	}
	// each source ends with the level 13 (ym.md 5.1)
	linear, levels = append(linear, 13), append(levels, 13)
	if got := recorded(0, sample); !slices.Equal(got, linear) {
		t.Errorf("linear sound becomes %v, and the nearest levels are %v", got, linear)
	}
	if got := recorded(ym.DrumsAre4Bit, sample); !slices.Equal(got, levels) {
		t.Errorf("levels become %v, and the low four bits are %v", got, levels)
	}
	want := []int{0, 11, 13, 14, 15, 13}
	if got := recorded(0, []byte{0, 64, 128, 192, 255}); !slices.Equal(got, want) {
		t.Errorf("0, 64, 128, 192 and 255 become %v, and the nearest levels are %v", got,
			want)
	}
}

// A tune repeats to the loop frame of the dump, which can be the last row,
// and to row 0 where that is past the last row. A caller can select another
// row, or none for a tune that plays once (ym.md 8.2, 8.3).
func TestTheRowATuneRepeatsToIsARowOfTheDump(t *testing.T) {
	data := ym5(make([][16]byte, 8))
	for _, one := range []struct {
		loop uint32
		row  int
	}{{0, 0}, {7, 7}, {8, 0}, {9, 0}, {1<<32 - 1, 0}} {
		binary.BigEndian.PutUint32(data[28:], one.loop)
		song, err := ym.Read(data)
		if err != nil {
			t.Fatal(err)
		}
		if at, does := ym.Of(song, "a test").Table.Repeat(); !does || at != one.row ||
			ym.Row(song) != one.row {
			t.Errorf("loop frame %d repeats to %d, %v", one.loop, at, does)
		}
	}
	song, err := ym.Read(data)
	if err != nil {
		t.Fatal(err)
	}
	for _, row := range []int{8, 9, 1<<31 - 1, -1} {
		want := fmt.Sprintf("row %d is outside the dump, whose rows are 0 to 7", row)
		if _, err := ym.AtRow(song, "a test", row, true); err == nil || err.Error() != want {
			t.Errorf("row %d reads as %v", row, err)
		}
	}
	for _, repeats := range []bool{true, false} {
		reading, err := ym.AtRow(song, "a test", 7, repeats)
		if err != nil {
			t.Fatal(err)
		}
		if _, does := reading.Tune.Table.Repeat(); does != repeats {
			t.Errorf("the tune repeats: %v, and %v was fixed", does, repeats)
		}
	}
}

// The slots with a sinus and those with a sample that the dump does not have
// are counted separately, and their sum is the number of dropped slots (ym.md
// 9).
func TestASinusAndAMissingSampleAreTwoCounts(t *testing.T) {
	var sinus, sample [16]byte
	sinus[1], sinus[6], sinus[14] = 2<<6|1<<4, 1<<5, 100
	sample[3], sample[8], sample[9], sample[15] = 1<<6|2<<4, 1<<5, 5, 100
	data := ym5([][16]byte{sinus, sinus, sample, {}})
	copy(data, "YM6!")
	song, err := ym.Read(data)
	if err != nil {
		t.Fatal(err)
	}
	reading, err := ym.AtRow(song, "a test", 0, true)
	if err != nil {
		t.Fatal(err)
	}
	if want := (ym.Said{Unsupported: 2, Missing: 1}); reading.Said != want {
		t.Errorf("the counts are %+v", reading.Said)
	}
	if reading.Said.Dropped() != 3 {
		t.Errorf("%d slots are not read", reading.Said.Dropped())
	}
}
