package ym

import (
	"fmt"
	"strconv"

	"github.com/odipar/ymxs/go/ymxs"
)

// This file converts a YM dump to a tune, one row for each frame (doc/ym.md).
//
// A dump has the value of every register in every frame. A row sets only the
// registers whose value changed, and leaves out two kinds: a register that an
// effect runs on, and the period of a tone or noise that is silent in that
// frame (SPEC.md 6, rules 1 and 5).
//
// Each frame has two effect slots, for Timers A and D. A slot becomes a
// start, a change or a stop of its timer, with one of these sources.
//
// - A square wave: its level, and then 0.
// - A buzzer: the envelope shape, which restarts the envelope at each tick.
// - A recording: the levels of a sample, and then a level in the middle. The
//   tone and noise of its voice are muted while it plays. A square wave on
//   the same voice is left out meanwhile.
//
// The repeat row sets the other registers again also where the value is the
// same, and starts or stops the effects again, so that the loop sounds the
// same each time.

// fits is the bits that fit each register. In a dump the other bits are for
// the effects.
var fits = [14]int{0xFF, 0x0F, 0xFF, 0x0F, 0xFF, 0x0F, 0x1F, 0x3F,
	0x1F, 0x1F, 0x1F, 0xFF, 0xFF, 0x0F}

// park is the last level of a recording. It is near the middle of the range,
// so that the next write of the volume does not click.
const park = 13

// limits is the smallest byte of linear sound for each level from 1 to 15
// (ym.md 2.2).
var limits = [15]int{1, 3, 4, 5, 7, 10, 14, 20, 28, 39, 55, 77, 109, 154, 218}

// levels is the level of each byte of linear sound: the number of limits that
// are at most the byte.
var levels = func() [256]byte {
	var out [256]byte
	for _, limit := range limits {
		for value := limit; value < len(out); value++ {
			out[value]++
		}
	}
	return out
}()

// timerOf is the timer of each slot.
var timerOf = [2]ymxs.Timer{ymxs.TimerA, ymxs.TimerD}

// Said is the counts for the report of the tool (ym.md 9).
type Said struct {
	Unsupported int // the slots with a sinus, which is not supported
	Missing     int // the slots with a sample that the dump does not have
	Preempted   int
	CutAtRepeat int
}

// Dropped returns the dropped slots of both kinds.
func (s Said) Dropped() int {
	return s.Unsupported + s.Missing
}

// Reading is a tune and its counts.
type Reading struct {
	Tune ymxs.Tune
	Said Said
}

type reader struct {
	song   Song
	repeat int
	// the sources in the order of their first start; the number of a source
	// is its place here plus 1 (SPEC.md 1.9)
	started     []ymxs.Source
	known       map[int]*ymxs.Source
	samples     [][]byte
	unsupported int
	missing     int
	preempted   int
	cutAtRepeat int
}

// Of returns the tune of the song, which repeats to the loop frame of the
// dump. writer is for the writer field.
func Of(song Song, writer string) ymxs.Tune {
	return reading(song, writer, Row(song), true).Tune
}

// Row returns the repeat row of a dump: its loop frame, or 0 where that is
// past the last row (ym.md 8.3).
func Row(song Song) int {
	loop := song.LoopFrame
	if loop >= 0 && loop < int64(song.Frames) {
		return int(loop)
	}
	return 0
}

// AtRow returns the tune and its counts, with the repeat row that the caller
// selects. Without repeats the tune plays once. A row outside the dump is an
// error (ym.md 8.2).
func AtRow(song Song, writer string, repeat int, repeats bool) (Reading, error) {
	if repeats && (repeat < 0 || repeat >= song.Frames) {
		return Reading{}, fmt.Errorf("row %d is outside the dump, whose rows are 0 to %d",
			repeat, song.Frames-1)
	}
	return reading(song, writer, repeat, repeats), nil
}

func reading(song Song, writer string, repeat int, repeats bool) Reading {
	at := repeat
	if !repeats {
		at = song.Frames
	}
	r := &reader{song: song, repeat: at, known: map[int]*ymxs.Source{}}
	fourBit := song.Attribute&DrumsAre4Bit != 0
	r.samples = make([][]byte, len(song.Drums))
	for i, drum := range song.Drums {
		r.samples[i] = make([]byte, len(drum))
		for j, one := range drum {
			if fourBit {
				r.samples[i][j] = one & 15
			} else {
				r.samples[i][j] = levels[one]
			}
		}
	}
	registers, operations := r.run()
	rows := make([]ymxs.Row, song.Frames)
	for f := 0; f < song.Frames; f++ {
		rows[f] = ymxs.Row{Registers: registers[f], Operations: operations[f]}
	}
	table := ymxs.Once(rows)
	if repeats {
		table = ymxs.Repeating(rows, repeat)
	}
	// An operation leaves out the fields that its timer keeps (SPEC.md 1.7).
	tune := ymxs.Lean(ymxs.Tune{Metadata: ymxs.Metadata{Title: song.Name, Composer: song.Author,
		Writer: writer, Comments: song.Comment}, Rate: song.PlayerHz, Sources: r.started,
		Table: table})
	return Reading{Tune: tune,
		Said: Said{Unsupported: r.unsupported, Missing: r.missing, Preempted: r.preempted,
			CutAtRepeat: r.cutAtRepeat}}
}

func (r *reader) run() ([]map[ymxs.Register]int, []map[ymxs.Timer]ymxs.Operation) {
	frames := r.song.Frames
	var registers []map[ymxs.Register]int
	var operations []map[ymxs.Timer]ymxs.Operation
	var wrote [14]int
	for i := range wrote {
		wrote[i] = -1
	}
	running := [2]effectSlot{emptySlot, emptySlot}
	var runs [2]*ymxs.Source
	prescalerNow := [2]ymxs.Prescaler{ymxs.By4, ymxs.By4}
	countNow := [2]int{0, 0}
	drumEnd := [2]int{-1, -1}
	stopAtRepeat := [2]bool{false, false}
	lastKind := [2]int{noneKind, noneKind}
	var lastTarget [2]ymxs.Register
	lastRan := [2]bool{false, false}
	for f := 0; f < frames; f++ {
		keyframe := f == r.repeat
		if keyframe {
			for i := range wrote {
				wrote[i] = -1
			}
			lastKind = [2]int{noneKind, noneKind}
			lastRan = [2]bool{false, false}
			for i := 0; i < 2; i++ {
				stopAtRepeat[i] = running[i].On()
			}
		}
		reg := r.registers(f)
		slot := slotsOf(r.song, f)
		var source [2]*ymxs.Source
		// Recordings first: one keeps a square wave off its voice. A sinus
		// is dropped here too, so that its slot is off below.
		for i := 0; i < 2; i++ {
			if slot[i].On() && (slot[i].Kind == recordingKind || slot[i].Kind == sinusKind) {
				source[i] = r.source(slot[i])
				if source[i] == nil {
					slot[i] = emptySlot
				}
			}
		}
		for i := 0; i < 2; i++ {
			if !slot[i].On() || slot[i].Kind == recordingKind {
				continue
			}
			other := 1 - i
			drumStarts := slot[other].On() && slot[other].Kind == recordingKind &&
				slot[other].Voice == slot[i].Voice
			replaced := slot[other].On() && !drumStarts
			drumRuns := running[other].Kind == recordingKind &&
				running[other].Voice == slot[i].Voice && f < drumEnd[other] &&
				!keyframe && !replaced
			if slot[i].Kind == squareKind && (drumRuns || drumStarts) {
				slot[i] = emptySlot
				r.preempted++
				continue
			}
			source[i] = r.source(slot[i])
			if source[i] == nil {
				slot[i] = emptySlot
			}
		}
		// Of two effects on one register the second plays.
		if slot[0].On() && slot[1].On() && slot[0].Target == slot[1].Target {
			slot[0] = emptySlot
			drumEnd[0] = min(drumEnd[0], f)
		}
		// A recording that starts ends that of the other slot on its voice.
		for i := 0; i < 2; i++ {
			other := 1 - i
			if slot[i].Kind == recordingKind && !slot[other].On() &&
				running[other].Kind == recordingKind && running[other].Voice == slot[i].Voice {
				drumEnd[other] = min(drumEnd[other], f)
			}
		}
		here := map[ymxs.Timer]ymxs.Operation{}
		owned := 0
		for i := 0; i < 2; i++ {
			drum := running[i].Kind == recordingKind
			if !slot[i].On() {
				if keyframe && drum && f < drumEnd[i] {
					r.cutAtRepeat++
				}
				if drum && f < drumEnd[i] && !keyframe {
					// the recording plays on, since a dump marks only its
					// start
				} else if running[i].On() || keyframe {
					here[timerOf[i]] = ymxs.Stop{}
					running[i] = emptySlot
					runs[i] = nil
				}
			} else {
				sounds := source[i]
				starting := keyframe || slot[i].Kind == recordingKind ||
					running[i].Kind != slot[i].Kind ||
					running[i].Target != slot[i].Target ||
					runs[i] == nil || !ymxs.SourceEqual(*runs[i], *sounds)
				if starting {
					// A stopped timer has to begin a full period, so its
					// start sets TimerReset. A running timer reads the new
					// count at the end of its period.
					//
					// A square wave that replaces another on the same
					// register goes on at the same source row, so that the
					// wave has no jump.
					stopped := keyframe || !running[i].On() ||
						running[i].Kind == recordingKind && f >= drumEnd[i]
					unmoved := !keyframe && slot[i].Kind == squareKind &&
						lastKind[i] == squareKind && lastRan[i] &&
						lastTarget[i] == slot[i].Target
					// A start sets every field, and has the identity for
					// every register (ym.md 7.4 step 4).
					number := 0
					for at, one := range r.started {
						if ymxs.SourceEqual(one, *sounds) {
							number = at + 1
							break
						}
					}
					if number == 0 {
						r.started = append(r.started, *sounds)
						number = len(r.started)
					}
					here[timerOf[i]] = ymxs.Starting(number, ymxs.Setting(slot[i].Target),
						slot[i].Prescaler, slot[i].Count, stopped, !unmoved, false, nil,
						ymxs.Whole(*sounds))
					running[i] = slot[i]
					runs[i] = sounds
					lastKind[i] = slot[i].Kind
					lastTarget[i] = slot[i].Target
					lastRan[i] = true
					if slot[i].Kind == recordingKind {
						drumEnd[i] = f + ymxs.Frames(ymxs.SourceSize(*sounds),
							slot[i].Prescaler, slot[i].Count, r.song.PlayerHz)
					}
				} else if slot[i].Prescaler != prescalerNow[i] ||
					slot[i].Count != countNow[i] {
					here[timerOf[i]] = ymxs.Retune(slot[i].Prescaler, slot[i].Count,
						false, false)
				}
				prescalerNow[i] = slot[i].Prescaler
				countNow[i] = slot[i].Count
			}
			if running[i].Kind == squareKind || running[i].Kind == recordingKind {
				owned |= 1 << ymxs.Number(running[i].Target)
			}
			if running[i].Kind == recordingKind {
				reg[7] |= 0x09 << running[i].Voice
			}
		}
		silent := silent(reg, owned)
		sets := map[ymxs.Register]int{}
		for c := 0; c < 13; c++ {
			if owned&(1<<c) != 0 {
				wrote[c] = -1 // the effect owns the register
			} else if silent&(1<<c) == 0 && reg[c] != wrote[c] {
				sets[ymxs.Registers[c]] = reg[c]
				wrote[c] = reg[c]
			}
		}
		if reg[13] >= 0 {
			sets[ymxs.R13] = reg[13] // restarts the envelope
		}
		registers = append(registers, sets)
		operations = append(operations, here)
	}
	// The repeat row has a stop for each slot that is off. It is removed
	// again where the slot was off both before that row and at the end of the
	// tune.
	if r.repeat < frames {
		for i := 0; i < 2; i++ {
			_, stops := operations[r.repeat][timerOf[i]].(ymxs.Stop)
			if stops && running[i].Kind == recordingKind && drumEnd[i] > frames {
				r.cutAtRepeat++
			}
			if stops && !stopAtRepeat[i] && !running[i].On() {
				delete(operations[r.repeat], timerOf[i])
			}
		}
	}
	return registers, operations
}

// silent returns the period registers of a frame that are silent, one bit for
// each register. A tone is silent where its bit in R7 is set, or where the
// volume is 0 and no effect runs on it. R6 is silent where the noise of all
// three voices is (SPEC.md 6, rule 5).
func silent(reg [14]int, owned int) int {
	inputs := reg[7] // the bits of SPEC.md 2.4
	for v := 0; v < 3; v++ {
		if reg[8+v] == 0 && owned&(1<<(8+v)) == 0 {
			inputs |= 0x09 << v
		}
	}
	out := 0
	if inputs&0x38 == 0x38 {
		out = 1 << 6
	}
	for v := 0; v < 3; v++ {
		if inputs&(1<<v) != 0 {
			out |= 3 << (2 * v)
		}
	}
	return out
}

// registers returns the registers R0 to R13 of one frame without the bits of
// the effects. R13 is -1 where the frame does not write it.
func (r *reader) registers(frame int) [14]int {
	values := r.song.Values
	var out [14]int
	for i := 0; i < 14; i++ {
		out[i] = int(values[i][frame]) & fits[i]
	}
	if values[13][frame] == 0xFF {
		out[13] = -1
	}
	return out
}

// source returns the source of a slot, or nil for a slot that is dropped. A
// new source is added to the list.
func (r *reader) source(slot effectSlot) *ymxs.Source {
	data := slot.Data & 15
	if slot.Kind == recordingKind {
		data = slot.Data & 31
	}
	if slot.Kind == sinusKind {
		r.unsupported++
		return nil
	}
	if slot.Kind == recordingKind && data >= len(r.samples) {
		r.missing++
		return nil
	}
	key := slot.Kind<<8 | data
	if found, known := r.known[key]; known {
		return found
	}
	built := r.build(slot.Kind, data)
	r.known[key] = &built
	return &built
}

func (r *reader) build(kind, data int) ymxs.Source {
	switch kind {
	case squareKind:
		// The level comes first. The row that starts the wave leaves the
		// volume as it is, so for one period the voice has its old level, and
		// then the first tick writes this one.
		return ymxs.RepeatingSource("square "+strconv.Itoa(data), []int{data, 0}, 0)
	case buzzerKind:
		return ymxs.RepeatingSource("buzzer "+strconv.Itoa(data), []int{data}, 0)
	default:
		rows := make([]int, 0, len(r.samples[data])+1)
		for _, one := range r.samples[data] {
			rows = append(rows, int(one))
		}
		rows = append(rows, park)
		return ymxs.OnceSource("recording "+strconv.Itoa(data), rows)
	}
}
