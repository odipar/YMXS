package ym

import "github.com/odipar/ymxs/go/ymxs"

// Slot is one of the two effect slots of a frame (doc/ym.md 4).
//
// In a YM6 dump bits 7 and 6 of the code have the kind of the effect. In a
// YM5 dump the first slot is always a square wave and the second a recording.
type Slot struct {
	Kind      int            // None, Square, Recording, Sinus or Buzzer
	Voice     int            // the voice, 0 to 2
	Target    ymxs.Register  // the register that the ticks write
	Data      int            // a level, a sample or an envelope shape
	Prescaler ymxs.Prescaler // the prescaler of the timer
	Count     int            // the count of the timer
}

// None is a slot that is off.
const None = 0

// Square is a square wave on a volume register, known as a SID voice.
const Square = 1

// Recording is a sample on a volume register, known as a digidrum.
const Recording = 2

// Sinus is a sinus. This importer drops it: the original player does not play
// it either.
const Sinus = 3

// Buzzer is the envelope restarted at every tick, known as a sync buzzer.
const Buzzer = 4

// Empty is a slot that is off.
var Empty = Slot{Kind: None, Voice: 0, Target: ymxs.R0, Data: 0,
	Prescaler: ymxs.By4, Count: 1}

// On reports whether the slot has an effect.
func (s Slot) On() bool {
	return s.Kind != None
}

// filed is the registers of each slot: its code, its prescaler and its count.
var filed = [2][3]int{{1, 6, 14}, {3, 8, 15}}

// Slots returns the two slots of a frame.
func Slots(song Song, frame int) [2]Slot {
	ym6 := song.Format == "YM6!"
	r := song.Values
	var out [2]Slot
	for slot := 0; slot < 2; slot++ {
		code := int(r[filed[slot][0]][frame]) & 0xF0
		voice := ((code >> 4) & 3) - 1
		selects := int(r[filed[slot][1]][frame]) >> 5
		count := int(r[filed[slot][2]][frame])
		if voice < 0 || selects == 0 || count == 0 {
			out[slot] = Empty
			continue
		}
		kind := Recording
		if ym6 {
			kind = (code >> 6) + 1
		} else if slot == 0 {
			kind = Square
		}
		target := ymxs.R13
		if kind != Buzzer {
			target = ymxs.Registers[8+voice]
		}
		out[slot] = Slot{Kind: kind, Voice: voice, Target: target,
			Data:      int(r[8+voice][frame]) & 0x1F,
			Prescaler: ymxs.Prescalers[selects-1], Count: count}
	}
	return out
}
