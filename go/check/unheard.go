package check

import (
	"maps"
	"slices"

	"github.com/odipar/ymxs/go/ymxs"
)

// This file is the filter for rule 5 of SPEC.md 6 (doc/tools.md 3.9).

// A place describes what a row does with a period, for Unheard.
type place int

const (
	keeps  place = iota // the row keeps its value, and can set an earlier one
	leaves              // rule 5 counts the row: it leaves the period out
	uses                // an effect runs on the period, or waits to start on it
	copies              // as uses, with copy from frame
	ends                // the last row of a tune that plays once, in a silence
)

// Unheard returns the tune without the periods that rule 5 reports for its
// rows, and the number of values that it leaves out. The first row after a
// silence sets a period that has changed in it. So each row in which the tone
// or the noise is heard has the same period as before, in every pass. The
// tune must have no errors.
func Unheard(tune ymxs.Tune) (ymxs.Tune, int) {
	u := &unheard{rows: slices.Clone(tune.Table.Rows), places: places(tune),
		repeat: ymxs.None}
	if repeat, repeats := tune.Table.Repeat(); repeats {
		u.repeat = repeat
	}
	for period, registers := range periods {
		for _, register := range registers {
			u.leave(period, register)
		}
	}
	if u.repeat == ymxs.None {
		tune.Table = ymxs.Once(u.rows)
	} else {
		tune.Table = ymxs.Repeating(u.rows, u.repeat)
	}
	return tune, u.left
}

// places returns what each row does with each period. The check goes through
// the loop twice, since an effect that no row stops goes on from the last row
// to the repeat row. A row leaves a period out only where it can do so in both
// passes.
func places(tune ymxs.Tune) [][4]place {
	w := newWriting(tune)
	w.places = [][4]place{}
	rows := tune.Table.Rows
	repeat, repeats := tune.Table.Repeat()
	if repeats {
		w.again = len(rows)
		w.tune.Table = ymxs.Repeating(slices.Concat(rows, rows[repeat:]), repeat)
	}
	w.run()
	first := w.places[:len(rows)]
	for at, second := range w.places[len(rows):] {
		for period := range second {
			one := &first[repeat+at][period]
			switch {
			case *one == second[period]:
			case *one == copies || second[period] == copies:
				*one = copies
			case *one == uses || second[period] == uses:
				*one = uses
			default:
				*one = keeps
			}
		}
	}
	return first
}

// placed records what this row does with each period.
func (w *writing) placed(at int, row ymxs.Row) {
	silent := 0
	for _, one := range w.silences {
		silent |= one.inputs
	}
	_, repeats := w.tune.Table.Repeat()
	var out [4]place
	for period, of := range inputs {
		switch {
		case w.used(at, periods[period]):
			out[period] = uses
			if w.copied(at, periods[period]) {
				out[period] = copies
			}
		case silent&of != of || at == 0 || w.repeats(at) ||
			period != noise && row.Syncs[ymxs.Voice(period)]:
			out[period] = keeps
		case !repeats && at == len(w.tune.Table.Rows)-1:
			out[period] = ends
		default:
			out[period] = leaves
		}
	}
	w.places = append(w.places, out)
}

// used reports whether an effect runs on one of the registers, or waits to
// start on it.
func (w *writing) used(at int, registers []ymxs.Register) bool {
	return slices.ContainsFunc(w.effects(at), func(one effect) bool {
		return one.writes(registers)
	})
}

// copied reports whether copy from frame runs on one of the registers, or
// waits to start on it. The value of the row then comes at the first tick
// (SPEC.md 3.8.3).
func (w *writing) copied(at int, registers []ymxs.Register) bool {
	return slices.ContainsFunc(w.effects(at), func(one effect) bool {
		return one.copies() && one.writes(registers)
	})
}

// effects returns the effects that run in this row or wait to start, and the
// pending starts that a later one replaced.
func (w *writing) effects(at int) []effect {
	var out []effect
	for _, timer := range ymxs.Timers {
		if runs, on := w.runs(timer, at); on {
			out = append(out, runs.effect)
		}
		if waits, on := w.pending[timer]; on {
			out = append(out, waits)
		}
		out = append(out, w.dropped[timer]...)
	}
	return out
}

// writes reports whether the target of the effect has one of the registers.
func (e effect) writes(registers []ymxs.Register) bool {
	return slices.ContainsFunc(written(e.target()),
		func(register ymxs.Register) bool { return has(registers, register) })
}

// unheard is the rows of the new tune, and what each row does with each
// period. A row is copied before a value in it changes. repeat is the repeat
// row, or None, and left the number of values that were left out.
type unheard struct {
	rows   []ymxs.Row
	places [][4]place
	repeat int
	left   int
}

// known is the value of a register. It is not set where the value is not
// known: before a row sets the register, and after an effect ran on it.
type known struct {
	value int
	set   bool
}

// leave leaves out the values of one register in the silent rows. The row
// after the silence sets the last of them, where it does not set the register
// itself. Where the chip still has the value from before the silence, that row
// leaves it out too.
//
// In three cases that row cannot set the value, and the last silent row that
// sets the register keeps it: an effect runs on the period from there, copy
// from frame runs there, so that the value of the row comes at the first tick
// (SPEC.md 3.8.3), or that row is the repeat row and the value is not the same
// in each pass.
func (u *unheard) leave(period int, register ymxs.Register) {
	before, after := known{}, u.after(period, register, len(u.rows))
	if u.repeat != ymxs.None {
		before = u.after(period, register, u.repeat)
	}
	var chip known
	var silent []int // the rows of this silence that set the register
	for at := range u.rows {
		place := u.places[at][period]
		if place == leaves {
			if _, sets := u.rows[at].Registers[register]; sets {
				silent = append(silent, at)
			}
			continue
		}
		u.silence(silent, period, register, chip, at, at != u.repeat, after)
		silent = silent[:0]
		if at == u.repeat {
			chip = known{} // the next pass comes here from the last row
			if before == after {
				chip = before
			}
		}
		if value, sets := u.rows[at].Registers[register]; sets {
			chip = known{value, true}
		}
		if place == uses || place == copies {
			chip = known{}
		}
	}
	// a tune that plays once has no silence here: its last row is not in one
	u.silence(silent, period, register, chip, u.repeat, false, before)
}

// silence leaves out the values of the register in these rows. to is the row
// that is played after them. It can always set the last value where every is
// set. Otherwise it can do so only for the value other, which the register
// has there when the row is reached the other way.
func (u *unheard) silence(silent []int, period int, register ymxs.Register, chip known,
	to int, every bool, other known) {
	if len(silent) == 0 {
		return
	}
	end := silent[len(silent)-1]
	last := known{u.rows[end].Registers[register], true}
	value, sets := u.rows[to].Registers[register]
	free := u.places[to][period] == keeps
	switch {
	case sets && every && free && chip == known{value, true}:
		silent = append(silent, to)
	case sets && u.places[to][period] != copies, chip == last, u.places[to][period] == ends:
	case free && (every || other == last):
		u.change(to)[register] = last.value
	default:
		silent = silent[:len(silent)-1]
	}
	for _, at := range silent {
		delete(u.change(at), register)
		u.left++
	}
}

// after returns the value of the register after the rows before end, in the
// first pass.
func (u *unheard) after(period int, register ymxs.Register, end int) known {
	for at := end - 1; at >= 0; at-- {
		if place := u.places[at][period]; place == uses || place == copies {
			break
		}
		if value, sets := u.rows[at].Registers[register]; sets {
			return known{value, true}
		}
	}
	return known{}
}

// change returns the registers of a row for a change, as a copy, so that the
// tune of the caller keeps its values.
func (u *unheard) change(at int) map[ymxs.Register]int {
	registers := maps.Clone(u.rows[at].Registers)
	if registers == nil {
		registers = map[ymxs.Register]int{}
	}
	u.rows[at].Registers = registers
	return registers
}
