package check

import (
	"strconv"
	"testing"

	"github.com/odipar/ymxs/go/ymxs"
)

// note returns a note for a voice, with this number of rows. The fine tone
// goes up by step each row, modulo 256. The coarse tone and the volume are
// the row modulo 16.
func note(named string, rows, step int) ymxs.Source {
	values := make([][]int, rows)
	for at := range values {
		values[at] = []int{at * step % 256, at % 16, at % 16}
	}
	return ymxs.Source{Name: named, Table: ymxs.Repeating(values, 0)}
}

// identity returns the identity for every register of the target.
func identity(target ymxs.Target) map[ymxs.Register]int {
	out := map[ymxs.Register]int{}
	for _, register := range ymxs.TargetRegisters(target) {
		out[register] = ymxs.Identity
	}
	return out
}

// song returns a large tune without errors: 16,384 rows, in 128 patterns of
// 128. Timers A, B and D start a source every 8 rows, A and B on a voice and
// D on R10, each with the identity for every register of its target. In each
// 8 rows each timer changes the part of its volume three times, to one of
// four transformations. That makes 18,432 changes. The sources are lead, pad,
// bass and drum, and the transformations V15, V11, V7 and V3.
func song() ymxs.Tune {
	lead, pad, bass := note("lead", 512, 3), note("pad", 384, 5), note("bass", 640, 7)
	levels := make([]int, 256)
	for at := range levels {
		levels[at] = at % 16
	}
	drum := ymxs.RepeatingSource("drum", levels, 0)
	sources := []ymxs.Source{lead, pad, bass, drum}
	var volumes []ymxs.Transformation
	for _, n := range []int{15, 11, 7, 3} {
		entries := make([]int, 16)
		for k := range entries {
			entries[k] = k * n / 15
		}
		volumes = append(volumes, ymxs.Transformation{Name: "V" + strconv.Itoa(n),
			Entries: entries})
	}
	starting := func(number int, target ymxs.Target) ymxs.Start {
		return ymxs.Starting(number, target, ymxs.By50, 60, true, true, false,
			identity(target), ymxs.Whole(sources[number-1]))
	}
	rows := make([]ymxs.Row, 16384)
	for at := range rows {
		rows[at] = ymxs.Row{Registers: map[ymxs.Register]int{},
			Operations: map[ymxs.Timer]ymxs.Operation{}}
	}
	for block := 0; block < len(rows)/8; block++ {
		at := block * 8
		voices := [][]int{{1, 2}, {3, 1}}
		for i, timer := range []ymxs.Timer{ymxs.TimerA, ymxs.TimerB} {
			rows[at].Operations[timer] = starting(voices[i][block%2],
				ymxs.SetVoice{Voice: ymxs.Voice(i)})
		}
		rows[at].Operations[ymxs.TimerD] = starting(4, ymxs.Setting(ymxs.R10))
		for k, off := range []int{2, 4, 6} {
			part := (block*3+k)%len(volumes) + 1
			rows[at+off].Operations[ymxs.TimerA] = ymxs.Remap(
				map[ymxs.Register]int{ymxs.R8: part})
			rows[at+off].Operations[ymxs.TimerB] = ymxs.Remap(
				map[ymxs.Register]int{ymxs.R9: part})
			rows[at+off].Operations[ymxs.TimerD] = ymxs.Remap(
				map[ymxs.Register]int{ymxs.R10: part})
		}
	}
	return ymxs.Tune{Rate: 50, Sources: sources, Transformations: volumes,
		Table: ymxs.Repeating(rows, 0)}
}

// Counts the work of the check for that tune. For each timer with a change of
// the mapping it goes through the rows once to find the starts, and reads
// each start once. It then checks each of the four mappings once against
// those starts: 896 source rows on Timer A (lead and pad), 1,152 on Timer B
// (bass and lead) and 256 on Timer D (drum). A check of every change against
// every start would read 18,432 x 2,048 starts and 6,144 x 2,304 source rows.
// The figures are those of the Java CheckTest.
func TestATuneCheckReadsEachStartOnceAndEachMappingOnceATimer(t *testing.T) {
	w := &work{}
	if said := tuneOf(song(), w); len(said) != 0 {
		t.Fatalf("the song reads clean, and the check reports %q", said[0])
	}
	if want := (work{rows: 3 * 16384, starts: 6144,
		sources: 4 * (896 + 1152 + 256)}); *w != want {
		t.Errorf("the check reads %+v, and %+v is each start once and each mapping"+
			" once a timer", *w, want)
	}
}

// distinct returns a tune with 4,096 starts on Timer A, each of another
// source with 64 rows on R8. All sources have the name s. With remaps a
// change sets the part of R8 to the identity after every 64th start.
func distinct(remaps bool) ymxs.Tune {
	rows := make([]ymxs.Row, 2*4096)
	for at := range rows {
		rows[at] = ymxs.Row{Registers: map[ymxs.Register]int{},
			Operations: map[ymxs.Timer]ymxs.Operation{}}
	}
	sources := make([]ymxs.Source, 4096)
	for i := range sources {
		values := make([]int, 64)
		values[61], values[62], values[63] = i/256%16, i/16%16, i%16
		sources[i] = ymxs.RepeatingSource("s", values, 0)
		rows[2*i].Operations[ymxs.TimerA] = ymxs.Starting(i+1, ymxs.Setting(ymxs.R8),
			ymxs.By50, 60, true, true, false, nil, ymxs.Cut{First: 0, Last: 63})
		if remaps && i%64 == 0 {
			rows[2*i+1].Operations[ymxs.TimerA] = ymxs.Remap(
				map[ymxs.Register]int{ymxs.R8: ymxs.Identity})
		}
	}
	return ymxs.Tune{Rate: 50, Sources: sources, Table: ymxs.Repeating(rows, 0)}
}

// The check reads the starts on a timer only where the timer has a change of
// the mapping. It then reads each of the 4,096 starts once, and checks the
// mapping once against the 4,096 sources.
func TestDistinctSourcesOfOneNameAndRowCountAreReadOnce(t *testing.T) {
	w := &work{}
	tuneOf(distinct(false), w)
	if *w != (work{}) {
		t.Errorf("the check reads %+v of a tune without a change of the mapping", *w)
	}
	w = &work{}
	if said := tuneOf(distinct(true), w); len(said) != 0 {
		t.Fatalf("the tune reads clean, and the check reports %q", said[0])
	}
	if want := (work{rows: 8192, starts: 4096, sources: 4096 * 64}); *w != want {
		t.Errorf("the check reads %+v, and %+v is each start once and each mapping"+
			" once", *w, want)
	}
}
