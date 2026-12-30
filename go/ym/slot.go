package ym

import "github.com/odipar/ymxs/go/ymxs"

// effectSlot is one of the two effect slots of a frame (doc/ym.md 4).
//
// In a YM6 dump bits 7 and 6 of the code have the kind of the effect. In a
// YM5 dump the first slot is always a square wave and the second a recording.
type effectSlot struct {
	Kind      int            // noneKind to buzzerKind
	Voice     int            // the voice, 0 to 2
	Target    ymxs.Register  // the register that the ticks write
	Data      int            // a level, a sample or an envelope shape
	Prescaler ymxs.Prescaler // the prescaler of the timer
	Count     int            // the count of the timer
}

// noneKind is a slot that is off.
const noneKind = 0

// squareKind is a square wave on a volume register, known as a SID voice.
const squareKind = 1

// recordingKind is a sample on a volume register, known as a digidrum.
const recordingKind = 2

// sinusKind is a sinus. This importer drops it: the original player does not play
// it either.
const sinusKind = 3

// buzzerKind is the envelope restarted at every tick, known as a sync buzzer.
const buzzerKind = 4

// emptySlot is a slot that is off.
var emptySlot = effectSlot{Kind: noneKind, Voice: 0, Target: ymxs.R0, Data: 0,
	Prescaler: ymxs.By4, Count: 1}

// On reports whether the slot has an effect.
func (s effectSlot) On() bool {
	return s.Kind != noneKind
}

// filed is the registers of each slot: its code, its prescaler and its count.
var filed = [2][3]int{{1, 6, 14}, {3, 8, 15}}

// slotsOf returns the two slots of a frame.
func slotsOf(song Song, frame int) [2]effectSlot {
	ym6 := song.Format == "YM6!"
	r := song.Values
	var out [2]effectSlot
	for slot := 0; slot < 2; slot++ {
		code := int(r[filed[slot][0]][frame]) & 0xF0
		voice := ((code >> 4) & 3) - 1
		selects := int(r[filed[slot][1]][frame]) >> 5
		count := int(r[filed[slot][2]][frame])
		if voice < 0 || selects == 0 || count == 0 {
			out[slot] = emptySlot
			continue
		}
		kind := recordingKind
		if ym6 {
			kind = (code >> 6) + 1
		} else if slot == 0 {
			kind = squareKind
		}
		target := ymxs.R13
		if kind != buzzerKind {
			target = ymxs.Registers[8+voice]
		}
		out[slot] = effectSlot{Kind: kind, Voice: voice, Target: target,
			Data:      int(r[8+voice][frame]) & 0x1F,
			Prescaler: ymxs.Prescalers[selects-1], Count: count}
	}
	return out
}
