package ym_test

import (
	"encoding/binary"
	"fmt"
	"os"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/text"
	"github.com/odipar/ymxs/go/ym"
	"github.com/odipar/ymxs/go/ymxs"
)

// The packed dump of the test resources is the tune doc/tunes/circus.json
// records: the archive unpacks, the dump reads, and the reading is the
// tune the documents carry.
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

func TestWhatIsNotADumpIsRefused(t *testing.T) {
	for _, said := range []string{"", "nope", "YM4!LeOnArD!"} {
		if _, err := ym.Read([]byte(said)); err == nil {
			t.Errorf("%q reads as a dump", said)
		}
	}
}

// ym5 is a YM5! dump of these frames, a record of sixteen registers a
// frame.
func ym5(frames [][16]byte) []byte {
	out := []byte("YM5!LeOnArD!")
	out = binary.BigEndian.AppendUint32(out, uint32(len(frames)))
	out = binary.BigEndian.AppendUint32(out, 0) // records, not vectors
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

// ym-to-ymxs writes this version, every start leaving the parts its timer
// keeps, the identity for every register (tools.md 9.1, ym.md 7.4): a
// square wave of a YM5! dump is a start that selects its source by number,
// the tune has no transformations, and its timers have no mapping.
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

// A tune repeats to the loop frame of the dump, the last row included, and
// to row 0 where that is past the last row; a caller fixes a row of the
// dump, or none for a tune that plays once (ym.md 8.2, 8.3).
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

// The slots of a sinus and those of a sample outside the dump are two
// counts, and their sum is the slots not read (ym.md 9).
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
