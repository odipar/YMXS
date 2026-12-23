package ym_test

import (
	"encoding/binary"
	"math/rand"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ym"
	"github.com/odipar/ymxs/go/ymxs"
)

// In random dumps every register has the value of the dump at each row of two
// passes, except for the period of a silent tone or of silent noise (ym.md
// 6.6). The tunes are within all rules for writers (SPEC.md 6).
func TestEveryPeriodThatIsHeardIsThatOfTheDump(t *testing.T) {
	random := rand.New(rand.NewSource(5))
	older := 0
	for one := range 200 {
		rows := 1 + random.Intn(24)
		repeat := random.Intn(rows)
		frames := make([][16]byte, rows)
		for f := range frames {
			for r := range 13 {
				switch {
				case f > 0 && random.Intn(3) > 0:
					frames[f][r] = frames[f-1][r]
				case r >= 8 && r <= 10:
					frames[f][r] = byte(max(0, random.Intn(34)-16))
				case r < 6 && r%2 == 1:
					frames[f][r] = byte(random.Intn(16))
				case r == 7:
					frames[f][r] = byte(random.Intn(64))
				default:
					frames[f][r] = byte(random.Intn(32))
				}
			}
		}
		data := ym5(frames)
		binary.BigEndian.PutUint32(data[28:], uint32(repeat))
		song, err := ym.Read(data)
		if err != nil {
			t.Fatal(err)
		}
		tune := ym.Of(song, "a test")
		for _, line := range append(check.Tune(tune), check.Writing(tune)...) {
			t.Errorf("dump %d: %s", one, line)
		}
		var chip [14]int
		for at := range 2*rows - repeat {
			f := at
			if at >= rows {
				f = at - rows + repeat
			}
			for register, value := range tune.Table.Rows[f].Registers {
				chip[ymxs.Number(register)] = value
			}
			off := int(frames[f][7])
			for v := range 3 {
				if frames[f][8+v] == 0 {
					off |= 0b001001 << v
				}
			}
			for r := range 13 {
				silent := r < 6 && off>>(r/2)&1 == 1 || r == 6 && off>>3 == 7
				if silent && chip[r] != int(frames[f][r]) {
					older++
				} else if !silent && chip[r] != int(frames[f][r]) {
					t.Errorf("dump %d, R%d at row %d is %d, and the dump has %d", one, r,
						at, chip[r], frames[f][r])
				}
			}
		}
	}
	if older < 1000 {
		t.Errorf("%d values are older than the dump; the check is asleep", older)
	}
}
