package ym_test

import (
	"encoding/binary"
	"testing"

	"github.com/odipar/ymxs/go/ym"
	"github.com/odipar/ymxs/go/ymxs"
)

// ym3 returns a dump where register r of frame f is r*16+f, also in the bits
// that the register does not have. YM3b has loop at the end, least significant
// byte first (ym.md 2.6).
func ym3(format string, frames int, loop int) []byte {
	trailing := 0
	if format == "YM3b" {
		trailing = 4
	}
	data := make([]byte, 4+14*frames+trailing)
	copy(data, format)
	for r := 0; r < 14; r++ {
		for f := 0; f < frames; f++ {
			data[4+r*frames+f] = byte(r*16 + f)
		}
	}
	if trailing > 0 {
		binary.LittleEndian.PutUint32(data[len(data)-4:], uint32(loop))
	}
	return data
}

func TestAYm3DumpIsFourteenVectorsAndNoHeader(t *testing.T) {
	song, err := ym.Read(ym3("YM3!", 8, 0))
	if err != nil {
		t.Fatal(err)
	}
	if song.Format != "YM3!" || song.Frames != 8 || song.PlayerHz != 50 {
		t.Fatalf("%s, %d frames at %d Hz", song.Format, song.Frames, song.PlayerHz)
	}
	if song.LoopFrame != 0 || song.Name != "" || song.Author != "" || len(song.Drums) != 0 {
		t.Fatalf("loop %d, name %q, author %q, %d samples", song.LoopFrame, song.Name,
			song.Author, len(song.Drums))
	}
	for r := 0; r < 14; r++ {
		for f := 0; f < 8; f++ {
			if song.Values[r][f] != byte(r*16+f) {
				t.Errorf("R%d frame %d is %d", r, f, song.Values[r][f])
			}
		}
	}
	for r := 14; r < 16; r++ {
		for f := 0; f < 8; f++ {
			if song.Values[r][f] != 0 {
				t.Errorf("R%d is outside YM3 and frame %d is %d", r, f, song.Values[r][f])
			}
		}
	}
}

func TestYm3bNamesTheFrameTheDumpRepeatsTo(t *testing.T) {
	song, err := ym.Read(ym3("YM3b", 8, 3))
	if err != nil {
		t.Fatal(err)
	}
	if song.Format != "YM3b" || song.Frames != 8 || song.LoopFrame != 3 {
		t.Fatalf("%s, %d frames, loop %d", song.Format, song.Frames, song.LoopFrame)
	}
	if at, does := ym.Of(song, "a test").Table.Repeat(); !does || at != 3 {
		t.Errorf("the tune repeats to %d, %v", at, does)
	}
}

// The last four bytes of YM3b are a number without a sign, least significant
// byte first (ym.md 2.6).
func TestTheLoopFrameHasItsLeastSignificantByteFirst(t *testing.T) {
	data := ym3("YM3b", 8, 0)
	copy(data[len(data)-4:], []byte{4, 3, 2, 0xF1})
	song, err := ym.Read(data)
	if err != nil {
		t.Fatal(err)
	}
	if song.LoopFrame != 0xF1020304 {
		t.Errorf("the bytes 04 03 02 F1 read as loop frame %08X", song.LoopFrame)
	}
}

func TestALoopFramePastTheLastRowRepeatsToRowZero(t *testing.T) {
	song, err := ym.Read(ym3("YM3b", 8, 8))
	if err != nil {
		t.Fatal(err)
	}
	if at, does := ym.Of(song, "a test").Table.Repeat(); !does || at != 0 {
		t.Errorf("the rule of ym.md 8.3 returns %d, %v", at, does)
	}
}

// A dump can have as many frames as a tune can have rows (ym.md 3, SPEC.md
// 1.4).
func TestADumpHasAtMostTheRowsOfATune(t *testing.T) {
	song, err := ym.Read(ym3("YM3!", ymxs.MostRows, 0))
	if err != nil || song.Frames != 1048576 {
		t.Errorf("1048576 frames read as %d, %v", song.Frames, err)
	}
	_, err = ym.Read(ym3("YM3!", ymxs.MostRows+1, 0))
	if err == nil || err.Error() != "a frame count of 1048577" {
		t.Errorf("1048577 frames read as %v", err)
	}
}

func TestFrameBytesThatAreNotAWholeFrameAreAnError(t *testing.T) {
	whole := ym3("YM3!", 8, 0)
	for _, one := range []struct {
		data []byte
		said string
	}{
		{whole[:len(whole)-3],
			"the frames of a YM3! dump are 109 bytes, and a frame is 14 bytes"},
		{[]byte("YM3!"),
			"the frames of a YM3! dump are 0 bytes, and a frame is 14 bytes"},
	} {
		_, err := ym.Read(one.data)
		if err == nil || err.Error() != one.said {
			t.Errorf("%d bytes read as %v", len(one.data), err)
		}
	}
}

func TestAYm3DumpRunsNoEffect(t *testing.T) {
	song, err := ym.Read(ym3("YM3!", 8, 0))
	if err != nil {
		t.Fatal(err)
	}
	tune := ym.Of(song, "a test")
	if tune.Rate != 50 || ymxs.Size(tune.Table) != 8 {
		t.Fatalf("%d rows at %d Hz", ymxs.Size(tune.Table), tune.Rate)
	}
	if sources := tune.Sources; len(sources) != 0 {
		t.Errorf("R14 and R15 are zero, so every slot is off, and %d sources remain",
			len(sources))
	}
	if value := ymxs.Rows(tune)[1].Registers[ymxs.R2]; value != 33 {
		t.Errorf("R2 of frame 1 is %d", value)
	}
}
