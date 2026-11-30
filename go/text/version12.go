package text

import (
	"errors"
	"fmt"
	"strings"

	"github.com/odipar/ymxs/go/ymxs"
)

// A tune of a file of version 3 to 12, whose starts and remaps select a
// source and transformations by their number in the file, built into the
// structure (json.md 2.4). Both readers read a timer of such a file into
// Shapes, and Version12 builds the lists of the tune and the operations that
// select by number from them.
//
// The lists are those SPEC.md 1.9 of version 12 defined: the sources in
// first-start order, copy from frame excluded, two equal sources one, and
// the transformations in first-use order, rows, then timers A to D, then
// parts from part 0 within each start and remap, two equal transformations
// one. A start sets its target and the part of every register of its
// target, part i of its mapping for register i, the identity where the
// mapping has no parts. A remap sets, for each target a start on its timer
// runs on, part i for register i of that target.
//
// A row of such a file has a sync length of each voice, 1 where the row
// leaves the voice out, and Version12 builds the lengths the rows set, so
// that every frame has the length of its row (json.md 5.5).

// Shape is one row's operation on one timer as a file of version 3 to 12
// has it, before the lists of the tune are built: an Other, a Begin or a
// Remapping.
type Shape interface {
	shape()
}

// Other is a retune, a stop or a recut, read as the operation it is.
type Other struct {
	Operation ymxs.Operation
}

// Begin is a start: its source as the file numbers it, 0 for copy from
// frame, and its mapping as the part numbers of the file, part i for value
// i, none for the mapping 0 and for a file of version 6 or before.
type Begin struct {
	Source     int
	Target     ymxs.Target
	Prescaler  ymxs.Prescaler
	Count      int
	TimerReset bool
	PlaceReset bool
	Deferred   bool
	Parts      []int
	Cut        ymxs.Cut
}

// Remapping is a remap: its mapping as the part numbers of the file, none
// for the mapping 0.
type Remapping struct {
	Parts []int
}

func (Other) shape()     {}
func (Begin) shape()     {}
func (Remapping) shape() {}

// Version12 is the tune of a file of version 3 to 12: table the rows as read,
// each without its operations and with the sync lengths of the row as read, a
// voice absent at a length of 1, shapes the operations of each row as read,
// sources and transformations the lists of the file. The error is the line of
// the first mapping of another number of parts than a target of its timer
// reads, or a line for each source of the file no row starts and each
// transformation no row maps through (json.md 8.1, csv.md 5.1).
func Version12(title, composer, writer string, rate int, table ymxs.Table[ymxs.Row],
	shapes []map[ymxs.Timer]Shape, sources []ymxs.Source,
	transformations []ymxs.Transformation) (ymxs.Tune, error) {
	targets := targetsOf(shapes)
	if err := fit(shapes, targets); err != nil {
		return ymxs.Tune{}, err
	}
	// the number of each source of the file in the tune's list, and of each
	// transformation, 0 where no row selects it
	var started []ymxs.Source
	var used []ymxs.Transformation
	sourced := make([]int, len(sources))
	parted := make([]int, len(transformations))
	for _, row := range shapes {
		for _, timer := range ymxs.Timers {
			shape := row[timer]
			if begin, ok := shape.(Begin); ok && begin.Source > 0 &&
				sourced[begin.Source-1] == 0 {
				sourced[begin.Source-1] = numberOf(&started, sources[begin.Source-1],
					ymxs.SourceEqual)
			}
			for _, part := range partsOf(shape) {
				if part > 0 && parted[part-1] == 0 {
					parted[part-1] = numberOf(&used, transformations[part-1],
						ymxs.TransformationEqual)
				}
			}
		}
	}
	var wrong []string
	for at, source := range sources {
		if sourced[at] == 0 && !contains(started, source, ymxs.SourceEqual) {
			wrong = append(wrong, fmt.Sprintf("source %d, %s, is started by no row, and a"+
				" source a tune does not run is dropped where this form is read", at+1,
				ymxs.Reported(source.Name)))
		}
	}
	for at, transformation := range transformations {
		if parted[at] == 0 && !contains(used, transformation, ymxs.TransformationEqual) {
			wrong = append(wrong, fmt.Sprintf("transformation %d, %s, is used by no row, and"+
				" a transformation a tune does not map through is dropped where this form"+
				" is read", at+1, ymxs.Reported(transformation.Name)))
		}
	}
	if len(wrong) != 0 {
		return ymxs.Tune{}, errors.New(strings.Join(wrong, "\n"))
	}
	repeat, repeats := table.Repeat()
	lengths := lengthsOf(table.Rows, repeat, repeats)
	rows := make([]ymxs.Row, len(table.Rows))
	for at, row := range table.Rows {
		operations := map[ymxs.Timer]ymxs.Operation{}
		for timer, shape := range shapes[at] {
			switch s := shape.(type) {
			case Other:
				operations[timer] = s.Operation
			case Begin:
				mapping := map[ymxs.Register]int{}
				put(mapping, s.Target, s.Parts, parted)
				source := ymxs.Frame
				if s.Source != ymxs.Frame {
					source = sourced[s.Source-1]
				}
				operations[timer] = ymxs.Starting(source, s.Target, s.Prescaler, s.Count,
					s.TimerReset, s.PlaceReset, s.Deferred, mapping, s.Cut)
			case Remapping:
				mapping := map[ymxs.Register]int{}
				for _, target := range targets[timer] {
					put(mapping, target, s.Parts, parted)
				}
				// a remap on a timer no row starts a source on sets no part,
				// and the row leaves that timer
				if len(mapping) != 0 {
					operations[timer] = ymxs.Remap(mapping)
				}
			}
		}
		row.Operations = operations
		row.SyncSteps = lengths[at]
		rows[at] = row
	}
	out := ymxs.Once(rows)
	if repeats {
		out = ymxs.Repeating(rows, repeat)
	}
	return ymxs.Tune{Title: title, Composer: composer, Writer: writer, Rate: rate,
		Sources: started, Transformations: used, Table: out}, nil
}

// lengthsOf is the sync lengths the rows set, out of the sync length of each
// voice at each row of a file of version 12 or before, a voice absent at a
// length of 1. A row sets the length of a voice where it differs from the
// voice's length at the row before, row 0 where it differs from 1, and the
// repeat row also where it differs from the length at the last row, so the
// length a voice keeps after each row in every pass is its length at the row
// (json.md 5.5).
func lengthsOf(rows []ymxs.Row, repeat int, repeats bool) []map[ymxs.Voice]int {
	out := make([]map[ymxs.Voice]int, len(rows))
	for at, row := range rows {
		sets := map[ymxs.Voice]int{}
		for _, voice := range ymxs.Voices {
			length := ymxs.Steps(row, voice, ymxs.FirstSteps)
			before := ymxs.FirstSteps
			if at > 0 {
				before = ymxs.Steps(rows[at-1], voice, ymxs.FirstSteps)
			}
			loops := repeats && repeat == at &&
				length != ymxs.Steps(rows[len(rows)-1], voice, ymxs.FirstSteps)
			if length != before || loops {
				sets[voice] = length
			}
		}
		out[at] = sets
	}
	return out
}

// numberOf is the number of the value in the list, 1 upward, the value
// added at its end where the list has none equal to it.
func numberOf[T any](list *[]T, value T, equal func(a, b T) bool) int {
	for at, one := range *list {
		if equal(one, value) {
			return at + 1
		}
	}
	*list = append(*list, value)
	return len(*list)
}

// contains is whether the list has a value equal to the value.
func contains[T any](list []T, value T, equal func(a, b T) bool) bool {
	for _, one := range list {
		if equal(one, value) {
			return true
		}
	}
	return false
}

// partsOf is the part numbers of the file that a shape maps through: those
// of a start or a remap.
func partsOf(shape Shape) []int {
	switch s := shape.(type) {
	case Begin:
		return s.Parts
	case Remapping:
		return s.Parts
	}
	return nil
}

// put sets the part of each register of the target: part i of parts for
// register i, a transformation of the file numbered by the list of the tune
// through parted, and the identity for every register where the mapping has
// no parts.
func put(mapping map[ymxs.Register]int, target ymxs.Target, parts []int, parted []int) {
	for at, register := range ymxs.TargetRegisters(target) {
		part := ymxs.Identity
		if len(parts) != 0 {
			part = parts[at]
		}
		if part != ymxs.Identity {
			part = parted[part-1]
		}
		mapping[register] = part
	}
}

// targetsOf is the targets of the starts on each timer, in first-start
// order.
func targetsOf(shapes []map[ymxs.Timer]Shape) map[ymxs.Timer][]ymxs.Target {
	out := map[ymxs.Timer][]ymxs.Target{}
	for _, row := range shapes {
		for _, timer := range ymxs.Timers {
			begin, ok := row[timer].(Begin)
			if !ok || contains(out[timer], begin.Target, ymxs.TargetEqual) {
				continue
			}
			out[timer] = append(out[timer], begin.Target)
		}
	}
	return out
}

// fit verifies that each mapping of parts has a part for each value a
// target of its timer reads: a start's against its target, a remap's
// against the target of each start on its timer, in first-start order.
// Version 12 defined such a mapping as an error of the structure, and the
// parts of this version map a register each, so a reader reports it as an
// error of the form. The error is the line of the first, in row order and
// timer order.
func fit(shapes []map[ymxs.Timer]Shape, targets map[ymxs.Timer][]ymxs.Target) error {
	for at, row := range shapes {
		for _, timer := range ymxs.Timers {
			var against []ymxs.Target
			switch s := row[timer].(type) {
			case Begin:
				against = []ymxs.Target{s.Target}
			case Remapping:
				against = targets[timer]
			}
			parts := partsOf(row[timer])
			for _, target := range against {
				if reads := ymxs.TargetColumns(target); len(parts) != 0 &&
					len(parts) != reads {
					return fmt.Errorf("row %d: Timer %s: a mapping of %d parts on %s, which"+
						" reads %d", at, timer, len(parts), ymxs.TargetName(target), reads)
				}
			}
		}
	}
	return nil
}
