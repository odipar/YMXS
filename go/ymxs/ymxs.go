// Package ymxs has the structure of a tune. doc/SPEC.md defines what a player
// does with it on the YM2149 and the MC68901 of an Atari ST.
//
// A player reads one row of the tune a frame. The row sets registers, and
// starts, changes or stops an effect on each timer. The effect then writes to
// the registers at every tick of its timer: it reads the next row of its
// source, maps the values, and writes them to its target.
//
// A start selects its source by number, 0 for copy from frame. A mapping
// selects a transformation by number for each register, 0 for the identity,
// which writes the value as it is.
//
// The types do not depend on a file format. The packages text and csv read
// and write files, and the package check checks the rules of a tune.
package ymxs

// Multi is several tunes in one file. A player shows them as subtunes.
type Multi struct {
	Tunes []Tune
}

// Tune is one tune. A start selects one of the sources by number, and a
// mapping one of the transformations (SPEC.md 1.3, 1.9). The player reads one
// row of the table a frame, Rate frames a second.
//
// The two scales and the detunes are for the pitch targets. Most tunes have
// none, and a scale is then nil (SPEC.md 3.10).
type Tune struct {
	Metadata        Metadata
	Rate            int
	Sources         []Source
	Transformations []Transformation
	ToneScale       *Scale
	BuzzerScale     *Scale
	Detunes         []Detune
	Table           Table[Row]
}

// Metadata is the text of a tune for display.
//
// The composer wrote the music, the author made the tune, and the writer is
// the program or person that produced it. The comments are lines of text, with
// a line feed between them. Each of the five can be empty (SPEC.md 1.3).
type Metadata struct {
	Title    string
	Composer string
	Writer   string
	Author   string
	Comments string
}

// Table is rows, and the row to repeat to after the last one, unless the
// table plays once. The rows of a tune and those of a source are both such a
// table. A tune goes to its next row every frame, and a source every tick.
//
// The method Repeat returns the repeat row. It can be any int, also -1: the
// check reports one outside the rows (SPEC.md 1.11).
type Table[T any] struct {
	Rows    []T
	repeat  int  // the row it repeats to, where repeats is set
	repeats bool // whether the table repeats
}

// None is the repeat row that Repeat returns for a table that plays once.
const None = -1

// Repeating returns a table that repeats to row at.
func Repeating[T any](rows []T, at int) Table[T] {
	return Table[T]{Rows: rows, repeat: at, repeats: true}
}

// Once returns a table that plays once.
func Once[T any](rows []T) Table[T] {
	return Table[T]{Rows: rows, repeat: None}
}

// Repeat returns the row the table repeats to, and whether it repeats.
func (t Table[T]) Repeat() (int, bool) {
	return t.repeat, t.repeats
}

// Row is one row of a tune.
//
//   - Registers: the registers the row sets. It leaves the others as they are.
//   - Operations: an operation for each timer the row changes. An effect on
//     another timer keeps running.
//   - Syncs: true for each voice whose square wave the row restarts, before it
//     writes their periods (SPEC.md 3.9).
//   - SyncSteps: the sync lengths it sets, 1 to 16 (3.9.1). Another voice keeps
//     its length, which is 1 at the start of the tune (1.6).
//   - Claims, Restores: true for each timer the tune claims from the host
//     before this frame, or restores to it after the frame (4.7).
type Row struct {
	Registers  map[Register]int
	Operations map[Timer]Operation
	Syncs      [3]bool
	SyncSteps  map[Voice]int
	Claims     [4]bool
	Restores   [4]bool
}

// Operation is a Start, a Change or a Stop: it changes the effect of one
// timer. An effect is a source that plays on a target, through a mapping and
// under a cut. The prescaler and count of its timer set the rate (SPEC.md
// 1.7).
type Operation interface {
	operation()
}

// Start starts a source of the tune by its number, or copy from frame for
// number 0. A timer remembers its target, prescaler, count, mapping, note and
// detune, so a start can leave them nil and use the values the timer keeps. A
// start without a cut plays the whole source (SPEC.md 1.7).
//
// A Deferred start waits while an effect runs on the timer, until that effect
// reaches the last row of its cut. It keeps the values of its row, also where
// a Change comes in between (SPEC.md 3.5).
type Start struct {
	Source   int
	Target   Target
	Deferred bool
	Change   Change
}

// Change changes the prescaler, the count, parts of the mapping, the cut, the
// note or the detune. The new values are for the running effect, and the timer
// keeps them for a later start. A field that is nil stays as it is, and so
// does a register that is not in Mapping.
//
// Mapping has the number of a transformation for each register, 0 for the
// identity. Note is an entry of a scale and Detune the number of a detune of
// the tune, both for a pitch target (SPEC.md 3.10). A mapping has two more
// parts for a pitch target: LevelPart for the level of a row and ShapePart for
// its shape (3.10.4). The two resets are those of a start (3.4).
//
// To bend a note, change the count, or on a pitch target the note. To start
// the source again at the same rate, set only PlaceReset.
type Change struct {
	Prescaler  *Prescaler
	Count      *int
	Mapping    map[Register]int
	Cut        *Cut
	Note       *int
	Detune     *int
	LevelPart  *int
	ShapePart  *int
	TimerReset bool
	PlaceReset bool
}

// Stop stops the timer and its effect.
type Stop struct{}

// Cut is the rows of its source that an effect plays, First to Last, both
// included. A source that repeats goes from Last to its repeat row, or to
// First where the repeat row is outside the cut. A source that plays once
// ends at Last (SPEC.md 3.7).
//
// The zero Cut is row 0 alone. Whole returns the cut of every row.
type Cut struct {
	First int
	Last  int
}

func (Start) operation()  {}
func (Change) operation() {}
func (Stop) operation()   {}

// Target is the registers that a tick writes, one, two or three. The source
// has one value for each, and each value goes through the mapping of its
// register (SPEC.md 3.1.1). A pitch target reads a level in place of a
// period, and its mapping is the level part and the shape part (3.10.4).
type Target interface {
	target()
}

// SetRegister writes one register, any of R0 to R13.
type SetRegister struct {
	Register Register
}

// SetTone writes the tone period of a voice, fine and then coarse. With Sync
// the writes also restart the square wave (SPEC.md 3.9).
type SetTone struct {
	Voice Voice
	Sync  bool
}

// SetNoise writes the noise period and the volume of a voice. The three
// voices share one noise period, R6, so with two of these effects running the
// last tick decides it.
type SetNoise struct {
	Voice Voice
}

// SetEnvelope writes the envelope period, fine and then coarse.
type SetEnvelope struct{}

// SetVoice writes the tone period and the volume of a voice. A transformation
// on the volume alone scales a sample and leaves its pitch as it is. Bit 4 of
// the volume selects the envelope generator. With Sync the writes also
// restart the square wave, before the volume is written (SPEC.md 3.9).
type SetVoice struct {
	Voice Voice
	Sync  bool
}

// SetBuzzer writes the envelope period and the envelope shape. Every write of
// the shape restarts the envelope.
type SetBuzzer struct{}

// PitchTone writes the tone period of a voice, which a tick reads in the tone
// scale. A row of the source has a level, 0 to 15, which goes through the level
// part. The entry of the scale is the note of the timer plus the entry of its
// detune for that level (SPEC.md 3.10).
type PitchTone struct {
	Voice Voice
}

// PitchBuzzer writes the envelope period, which a tick reads in the buzzer
// scale, and the envelope shape. A row of the source has a level and the
// shape, which goes through the shape part (SPEC.md 3.10).
type PitchBuzzer struct{}

func (SetRegister) target() {}
func (SetTone) target()     {}
func (SetNoise) target()    {}
func (SetEnvelope) target() {}
func (SetVoice) target()    {}
func (SetBuzzer) target()   {}
func (PitchTone) target()   {}
func (PitchBuzzer) target() {}

// Source has the values an effect writes, one row a tick. A row has one, two
// or three values, one for each register of the target, and every row of a
// source has the same number. A value goes through the mapping before it is
// written (SPEC.md 3.2, 3.6).
type Source struct {
	Name  string
	Table Table[[]int]
}

// Transformation is a lookup table for source values: value k is written as
// Entries[k]. It has 1 to MostEntries entries of 0 to MostEntry. With one a
// tune can play a sample at another volume without a second copy of it
// (SPEC.md 3.6). On a pitch target it maps a level to another level, or a
// shape to another shape (3.10.4).
type Transformation struct {
	Name    string
	Entries []int
}

// Scale is a table of periods in equal steps of pitch, for the pitch targets
// (SPEC.md 3.10). Period is the period of entry 0 times 65,536. An entry has a
// higher pitch than the one before it, and the one Octave entries further has
// half its period. That number is 128 times a power of two, up to 16,384. A
// scale has entries 0 to 16,383.
type Scale struct {
	Period int
	Octave int
}

// Detune has the distance of each level of a pitch source from the note, in
// entries of the scale: Entries[k] is for level k. It has 1 to 16 entries. A
// positive one is a higher pitch than the note (SPEC.md 3.10).
type Detune struct {
	Name    string
	Entries []int
}

// Voice is one of the three voices of the YM2149.
type Voice int

// The three voices, A to C.
const (
	VoiceA Voice = iota
	VoiceB
	VoiceC
)

// Voices is every voice, in order.
var Voices = []Voice{VoiceA, VoiceB, VoiceC}

// String is the voice's letter, A to C.
func (v Voice) String() string {
	return string(rune('A' + int(v)))
}

// Register is a register of the YM2149 that a tune can write. The chip has
// two more, for its I/O ports, which are left to the host.
type Register int

// The fourteen registers, R0 to R13.
const (
	R0 Register = iota
	R1
	R2
	R3
	R4
	R5
	R6
	R7
	R8
	R9
	R10
	R11
	R12
	R13
)

// Registers is every register, in order.
var Registers = []Register{R0, R1, R2, R3, R4, R5, R6, R7, R8, R9, R10, R11, R12, R13}

// String is the register's name, R0 to R13.
func (r Register) String() string {
	return "R" + itoa(int(r))
}

// Timer is one of the four timers of the MC68901. Each can run one effect.
type Timer int

// The four timers.
const (
	TimerA Timer = iota
	TimerB
	TimerC
	TimerD
)

// Timers is every timer, in order.
var Timers = []Timer{TimerA, TimerB, TimerC, TimerD}

// String is the timer's letter, A to D.
func (t Timer) String() string {
	return string(rune('A' + int(t)))
}

// Prescaler is the first divisor of a timer. A timer ticks at its clock
// divided by the prescaler and by the count.
type Prescaler int

// The seven prescalers of the MC68901.
const (
	By4 Prescaler = iota
	By10
	By16
	By50
	By64
	By100
	By200
)

// Prescalers is every prescaler, in order.
var Prescalers = []Prescaler{By4, By10, By16, By50, By64, By100, By200}

// itoa is strconv.Itoa for a small number. With it this file imports no
// package.
func itoa(n int) string {
	if n < 10 {
		return string(rune('0' + n))
	}
	return string(rune('0'+n/10)) + string(rune('0'+n%10))
}
