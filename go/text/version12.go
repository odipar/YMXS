package text

import (
	"errors"
	"fmt"
	"strings"

	"github.com/odipar/ymxs/go/ymxs"
)

// This file converts a tune of a file up to version 12 to the current
// structure (json.md 2.4). The readers of JSON and CSV read each operation of
// such a file as a Shape, and Version12 makes the operations and lists of the
// tune from them.
//
// - Lists. In the file a start and a mapping select from the lists of the
//   file. The tune has the sources and transformations in the order in which
//   the rows first use them, and equal ones once, as SPEC.md 1.9 of version
//   12 defines. Rows are read in order, in each row timers A to D, and in
//   each mapping from part 0.
// - Mapping. In the file part i of a mapping is for value i of a source row.
//   In the tune it is for a register: the one that the target writes value i
//   to. A remap applies to the registers of every target that is started on
//   its timer.
// - Sync lengths. In the file each row has the length of every voice, and 1
//   where it has none. The tune sets a length only where it changes (json.md
//   5.5).

// Shape is the operation of one row on one timer, as the file has it: an
// Other, a Begin or a Remapping.
type Shape interface {
	shape()
}

// Other is a retune, a stop or a recut. It does not depend on the lists.
type Other struct {
	Operation ymxs.Operation
}

// Begin is a start. Its source is the number in the file, 0 for copy from
// frame. Its parts have the number in the file of the transformation for each
// value, and are empty where every part is the identity.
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

// Remapping is a remap, with parts as in Begin.
type Remapping struct {
	Parts []int
}

func (Other) shape()     {}
func (Begin) shape()     {}
func (Remapping) shape() {}

// Version12 builds the tune. table has the rows with their sync lengths but
// without operations, shapes the operations of each row, and sources and
// transformations the lists, all as the file has them. A voice without a sync
// length has length 1.
//
// It returns an error where a mapping does not have a part for each value of
// its target, or where no row uses a source or transformation of the file
// (json.md 8.1, csv.md 5.1).
func Version12(title, composer, writer string, rate int, table ymxs.Table[ymxs.Row],
	shapes []map[ymxs.Timer]Shape, sources []ymxs.Source,
	transformations []ymxs.Transformation) (ymxs.Tune, error) {
	targets := targetsOf(shapes)
	if err := fit(shapes, targets); err != nil {
		return ymxs.Tune{}, err
	}
	// the number in the tune of each source and transformation of the file, 0
	// where no row has used it yet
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
				// no row starts a source on this timer, so the remap has no
				// registers and is dropped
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

// lengthsOf returns the sync lengths that the rows set, from the length of
// every voice at every row (json.md 5.5). A row sets a length that differs
// from the row before; before row 0 the length is 1. The repeat row also sets
// one that differs from the last row, since the loop comes from there.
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

// numberOf returns the number of the value in the list, from 1 on. A value
// that is not in the list yet is added at the end.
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
