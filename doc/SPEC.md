# The YMXS format

YMXS defines a tune for the Atari ST: its data, and how a player performs
it on the two chips, the YM2149 for sound and the MC68901 for its timers.

| Task | Sections |
|---|---|
| Build a tune | [Structure](#1-the-tune-data-structure), [registers](#2-the-registers), [effects](#3-the-effects) |
| Play a tune | [Frame](#4-what-a-frame-does), [tick](#5-what-a-tick-does) |
| Check a tune | [Writer rules](#6-the-rules-a-writer-satisfies) |
| Compare implementations | [Recorder output](#7-what-a-recorder-reports) |
| Choose host behaviour | [Open choices](#8-what-a-later-version-defines) |

This document defines the structure of a tune and its playback.
[JSON](json.md) and [CSV](csv.md) are two files for that structure, and a
player can define a binary one. A reader looks at the version of a file
first, and reports an error for a version outside the **Read** range
(json.md 2.4). The tools write one of the **Write** versions in both forms
(json.md 2.1): 17 for a multi with a level part or a shape part (3.10.4),
otherwise 16 for one with a scale, a detune, a note or a pitch target
(3.10), and 15 for every other one.

| Structure | Write | Read |
|---|---|---|
| YMXS | 15, 16 or 17 | 3 to 17 |

**Conventions.** A clause is cited by its number (4.3 or 3.2.1), and a
rule of section 6 as rule 1, or rule 1(a) for one of its conditions. Text
after `Note:`, and a clause marked *informative*, explains and defines no
rule. A range includes both ends. An integer division drops the
remainder.

| Placeholder in a report | Meaning |
|---|---|
| `Rn` | Register |
| `setRn`, `setRm` | Target names from 3.1.2, including `setToneA` and `pitchToneA` |
| `NAME` | Text |
| Letter after `Timer` or `voice` | Timer or voice identifier |
| Other capital letters and `i` | Decimal numbers defined beside the report |

**Roles.**

| Role | Operation |
|---|---|
| Writer | Produce a structure free of errors (1.11) that satisfies section 6. |
| Reader | Decode a file into the structure. |
| Emitter | Encode the structure as a file. |
| Check | Report errors in order (1.11, 1.12) and warnings in order (6.5, 6.3). |
| Player | Perform frames and ticks on the chips (4, 5). |
| Recorder | Record each frame's register writes and timer operations (7). |
| Host | Select a tune (1.2) and call the player once per frame. |

The host owns bits 7 and 6 of R7 and every timer outside the tune. A tune
and its host can also share a timer. The host then owns it until the tune
claims it (1.10, 4.7).

**Terms.** A *frame* is one call of the player (4.2), a *tick* one
interrupt of a timer (5.1), and a *row* one entry of a table (1.6). The
rate of a tune is in frames per second (1.3), and the rate of an effect in
ticks per second (3.3.1).

| Term | Definition |
|---|---|
| *Pass* | Frames from row 0 through the last row (4.5) |
| *Loop* | Frames from the repeat row through the last row (4.5) |
| *Error of the structure* | A condition in 1.11 |
| *Error of the form* | A condition in json.md 8.1 or csv.md 5.1 |
| *Warning* | A breach of a rule of section 6 (6.5) |

Other terms are defined where they are used: *copy from frame* and *frame
value* in 3.8, *sync*, *step* and *sync length* in 3.9, *pitch target*,
*level*, *scale*, *note*, *detune*, *level part* and *shape part* in 3.10,
*running*, *idle* and *run out* in 6.2, and a *run* in 6.3.

---

## 1. The tune data structure

**1.1** These Java declarations define the structure and its names. All of
them are normative.

| Declaration | Meaning |
|---|---|
| `record` | Named fields in declared order |
| `sealed interface` with `permits` | One of the listed records |
| `enum` | One constant, numbered from 0 in declared order |
| `List<T>` | Sequence indexed from 0 |
| `Map<K, V>` | At most one value per key |
| `Set<T>` | Distinct values |
| `Optional<T>` | A T or absent |
| `OptionalInt` | An integer or absent |
| `int`, `Integer` | Signed 32-bit integer |
| `boolean` | True or false |
| `String` | Text, possibly empty |

```java
package org.ymxs;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

public interface YMXS {

    record Multi(List<Tune> tunes) { }

    record Tune(Metadata metadata, int rate, List<Source> sources,
                List<Transformation> transformations, Table<Row> table,
                Optional<Scale> toneScale, Optional<Scale> buzzerScale,
                List<Detune> detunes) {

        public Tune(Metadata metadata, int rate, List<Source> sources,
                    List<Transformation> transformations, Table<Row> table) {
            this(metadata, rate, sources, transformations, table,
                    Optional.empty(), Optional.empty(), List.of());
        }
    }

    record Metadata(String title, String composer, String writer,
                    String author, String comments) {

        public Metadata(String title, String composer, String writer) {
            this(title, composer, writer, "", "");
        }
    }

    record Table<T>(List<T> rows, OptionalInt repeat) { }

    record Row(Map<Register, Integer> registers,
               Map<Timer, Operation> operations,
               Set<Voice> syncs, Map<Voice, Integer> syncSteps,
               Set<Timer> claims, Set<Timer> restores) { }

    sealed interface Operation permits Start, Change, Stop { }

    record Start(int source, Optional<Target> target, boolean deferred,
                 Change change) implements Operation { }

    record Change(Optional<Prescaler> prescaler, OptionalInt count,
                  Map<Register, Integer> mapping, Optional<Cut> cut,
                  OptionalInt note, OptionalInt detune,
                  OptionalInt levelPart, OptionalInt shapePart,
                  boolean timerReset, boolean placeReset)
            implements Operation {

        public Change(Optional<Prescaler> prescaler, OptionalInt count,
                      Map<Register, Integer> mapping, Optional<Cut> cut,
                      OptionalInt note, OptionalInt detune,
                      boolean timerReset, boolean placeReset) {
            this(prescaler, count, mapping, cut, note, detune, OptionalInt.empty(),
                    OptionalInt.empty(), timerReset, placeReset);
        }

        public Change(Optional<Prescaler> prescaler, OptionalInt count,
                      Map<Register, Integer> mapping, Optional<Cut> cut,
                      boolean timerReset, boolean placeReset) {
            this(prescaler, count, mapping, cut, OptionalInt.empty(),
                    OptionalInt.empty(), timerReset, placeReset);
        }
    }

    record Stop() implements Operation { }

    record Cut(int first, int last) { }

    sealed interface Target permits SetRegister, SetTone, SetNoise,
            SetEnvelope, SetVoice, SetBuzzer, PitchTone, PitchBuzzer { }

    record SetRegister(Register register) implements Target { }

    record SetTone(Voice voice, boolean sync) implements Target { }

    record SetNoise(Voice voice) implements Target { }

    record SetEnvelope() implements Target { }

    record SetVoice(Voice voice, boolean sync) implements Target { }

    record SetBuzzer() implements Target { }

    record PitchTone(Voice voice) implements Target { }

    record PitchBuzzer() implements Target { }

    record Source(String name, Table<List<Integer>> table) { }

    record Transformation(String name, List<Integer> entries) { }

    record Scale(int period, int octave) { }

    record Detune(String name, List<Integer> entries) { }

    enum Register {
        R0, R1, R2, R3, R4, R5, R6, R7, R8, R9, R10, R11, R12, R13
    }

    enum Voice { A, B, C }

    enum Timer { A, B, C, D }

    enum Prescaler { BY_4, BY_10, BY_16, BY_50, BY_64, BY_100, BY_200 }
}
```

**1.2 A multi** is a list of one or more tunes. The host selects a tune by
its number, from 1. An error in one tune is an error of the whole multi
(1.11).

**1.3 A tune** has these parts.

- The metadata is five texts for display: the title, composer, writer,
  author and comments. The composer wrote the music, the author made the
  tune, and the writer is the program or person that produced the tune, for
  example `ym-to-ymxs`. This field is not the role Writer. The author is
  empty where the tune has none.
- The comments are lines of text about the tune, separated by line feeds
  (U+000A). They may be empty too.
- The rate is the number of host calls per second, from 1 to
  2,147,483,647.
- The sources, transformations and detunes are numbered lists (1.9).
- The tone scale and the buzzer scale have the periods for the pitch
  targets (3.10.2). Each is optional: a start on a pitch target needs the
  one of its target (1.11).
- The table has one row for each frame.

**1.4 A table** has R rows, at least 1, numbered from 0. The player reads
one row of the tune per frame (4), and one row of a source per tick (5). A
tune has at most 1,048,576 rows, which is 5.8 hours at 50 Hz.

**1.5 Row order.** The rows are read in order. After the last row, R - 1,
the table continues at its repeat row, from 0 to R - 1. A table without a
repeat row ends there.

**1.6 A row** sets each register at most once and has at most one
operation for each timer. A register that the row leaves out keeps its
value, and a timer that the row leaves out continues, unless it is
restored (4.7).

| Field | Frame step (4.2) | Action |
|---|---|---|
| `claims` | 3 | Claim listed timers (4.7). |
| `operations` | 3 | Apply listed operations (4.3). |
| `syncs` | 4 | Sync listed voices (3.9). |
| `registers` | 4 | Write listed registers (4.4). |
| `restores` | 5 | Return listed timers to the host (4.7). |

`syncSteps` sets the sync length of a voice, from 1 to 16. The length is 1
until a row sets it, and stays the same until another row does, also
across the wrap. A frame sync and a start on this row use the new length
(3.9.1, 3.9.3, 3.9.5). The first tick may still use the previous one
(3.9.4).

**1.7 Effects.** An *effect* writes the rows of a source to the registers
of a target, one row at each tick of a timer. Each of the four timers runs
at most one effect. The prescaler and the count of the timer set the rate
(3.3), a mapping changes the values on their way (3.6), and a cut selects
the rows that play (3.7). On a pitch target a row has a level, and the
note and the detune of the timer select a period for it (3.10).

| `Operation` (1.1) | Action (4.3) |
|---|---|
| `Start` | Start `source` at this frame. With `deferred` on a running timer, start it at the last tick of the current cut (3.5). |
| `Change` | Update the running effect with the fields that are set. |
| `Stop` | Stop the timer. |

A `Start` has a source, an optional `target`, a `deferred` flag and a
`change`. The `change` of a `Start`, and a `Change` by itself, have an
optional `prescaler`, `count`, `cut`, `note` and `detune`, the parts of
the mapping to set, and two reset flags (3.4). The parts are those of
registers, in `mapping`, and an optional `levelPart` and `shapePart` for a
pitch target (3.10.4).

A later operation can leave out a field that stays the same, because the
timer keeps these values, apart from the running effect.

| Field | Initial value |
|---|---|
| Target, prescaler, count, note, detune | Unset |
| Mapping part per register, level part, shape part | Identity (0) |

A `Start` or `Change` replaces the values it sets, at its frame, also on
an idle timer and for a deferred start. All other values stay, also
through a `Stop` and across the wrap. The values *after row N* include the
updates of row N, and a start on that row uses them. The cut is the
exception: a start that leaves it out plays the whole source (3.7.1).

**1.8 Targets, sources and mappings.** A target is one to three registers.
Its width is the number of values it reads from a source row: one for each
register, except on a pitch target (3.10.1). The width of a source is the
number of values in each of its rows, and the two widths are equal (3.1,
3.2). The mapping has a part for each register, and value i goes through
the part of register i (3.6). On a pitch target the level and the shape of
a row go through two other parts (3.10.4).

| Width | Target |
|---|---|
| 1 | `SetRegister`, `PitchTone` |
| 2 | `SetTone`, `SetNoise`, `SetEnvelope`, `PitchBuzzer` |
| 3 | `SetVoice`, `SetBuzzer` |

With `sync` set, `SetTone` and `SetVoice` restart the square wave of the
voice as they write its period (3.9).

**1.9 Sources, transformations and detunes** are each numbered from 1, in
list order. Unused entries and equal entries count too. A `Start` selects
a source by its number, a part of a mapping selects a transformation, and
the field `detune` selects a detune. Two numbers have a fixed meaning:
source 0 copies the values of the frame (3.8), and part 0 is the identity,
which leaves a value as it is.

**1.10 Timers.** The first owner of a timer depends on the operations the
tune has on it.

| Condition, first match | Timer | Initial owner |
|---|---|---|
| Any claim or restore | *Explicit* | Host |
| Any start | *Implicit* | Tune (4.1) |
| Changes or stops alone, or unused | Outside the tune | Host |

The *timers of the tune* are the explicit and the implicit ones, in A to D
order. From row 0 on, a claim passes a timer to the tune *at row N*, and a
restore passes it back to the host *after row N*. Between those the owner
stays the same. At the wrap the owner after the last row is the owner
before the repeat row; anything else is an error (1.11).

<a id="structure-errors"></a>

**1.11 Errors of the structure.** Each condition below is an error. A
check reports the line of every condition that applies, in the order of
1.12, which also defines which checks an earlier error skips.

- H is frames per second, T ticks per second and C a timer count.
- R counts rows. N is a tune row, J a source row and X a repeat row.
  F and L are the first and last rows of a cut.
- S counts sources, G transformations and B detunes. Q is a source number,
  P a transformation number and A a detune number. E counts entries.
- K is a key or a level, and I a note or another entry of a scale.
- W and Y are source row widths. U is the target width. Index i, from 0,
  identifies a value in a row and its corresponding target register.
- V is a value, M the register maximum (2.1) and D a sync length.

| condition | reported as |
|---|---|
| Empty multi | `a multi of no tunes: a host plays one` |
| Tune rate H < 1 | `a rate of H: a player is called at least once a second` |
| Empty tune table | `the tune has no rows: a clock reads one` |
| Tune table of R > 1,048,576 rows | `the tune has R rows, and a tune has 1 to 1048576` |
| Tune repeat row X outside 0 to R - 1 | `the tune has R rows and repeats to row X` |
| Tone scale, `period` V outside 1 to 268,402,687 (3.10.2) | `a period of V for entry 0: a tone scale has 1 to 268402687, which is 65536 times the period` |
| Buzzer scale, `period` V < 1 | `a period of V for entry 0: a buzzer scale has 1 to 2147483647, which is 65536 times the period` |
| Either scale, `octave` E not in 3.10.2 | `an octave of E entries: it has 128, 256, 512, 1024, 2048, 4096, 8192 or 16384` |
| Transformation length E outside 1 to 256 | `the transformation has E entries, and a transformation has 1 to 256` |
| Transformation entry K has V outside 0 to 255 | `entry K is V, and an entry is 0 to 255` |
| Detune length E outside 1 to 16 (3.10.3) | `the detune has E entries, and a detune has 1 to 16` |
| Register value V outside 0 to M | `Rn is 0 to M, and this row sets it to V` |
| `Start` missing kept prescaler (1.7) | `a start of no prescaler, and this timer keeps none` |
| `Start` missing kept count | `a start of no count, and this timer keeps none` |
| `Start` on a pitch target (3.10.1) missing kept note | `a start of no note, and this timer keeps none` |
| `Start` on a pitch target missing kept detune | `a start of no detune, and this timer keeps none` |
| `Start` on `pitchToneA`, `pitchToneB` or `pitchToneC`, tone scale absent | `a start on setRn, and the tune has no tone scale` |
| `Start` on `pitchBuzzer`, buzzer scale absent | `a start on setRn, and the tune has no buzzer scale` |
| `Start` of source 0 on a pitch target | `copy from frame on setRn, which reads levels and not the values of a frame` |
| `Change` without prescaler, count, mapping, cut, note, detune, level part, shape part or either reset | `a change of no field and no reset: a change sets one at least` |
| `Start` source Q outside 0 to S (1.9) | `a start of source Q, and the tune has S` |
| `Start` missing kept target (1.7) | `a start of no target, and this timer keeps none` |
| `Start` or `Change` count C outside 0 to 255 | `a count of C: a timer's data register is a byte, 0 to 255, and 0 counts 256` |
| `Start` or `Change` note I outside 0 to 16,383 (3.10.3) | `a note of I: a note is an entry of a scale, 0 to 16383` |
| `Start` or `Change` detune A outside 1 to B (1.9) | `a detune of A, and the tune has B` |
| T > 125,000 on `Start` or `Change` supplying prescaler or count, kept count 0 to 255 (3.3.4) | `a rate of T ticks a second: a 68000 at 8 MHz enters an interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it has` |
| `Start` with empty source | `the source has no rows: a clock reads one` |
| `Start` source repeat X outside 0 to R - 1 | `the source has R rows and repeats to row X` |
| `Start` source row J has V < 0 | `row J is V, and a register is 0 upward` |
| `Start` source, first row J of a width W outside 1 to 3 | `row J has W values, and a row of a source has 1 to 3` |
| `Start` source widths differ (W at row 0, Y at first mismatch) | `the source has rows of W and of Y values, and a source has one width` |
| `Start` source width W ≠ kept target width U (3.2.1) | `a source of W values a row on setRn, which reads U` |
| `Start` identity part i, row J value V > M (3.6.3) | `a source on setRn whose row J is V, and the target is 0 to M` |
| `Start` part i, row J key V > K (3.6.5) | `a source on setRn whose row J is V, and a key is 0 to K` |
| `Start` or `Change` part i, level part or shape part P outside 0 to G (1.9) | `a mapping through transformation P, and the tune has G` |
| `Start` part i, row J maps to V > M | `value i of row J maps to V on setRn, and the target is 0 to M` |
| `Start` on a pitch target, row J level V > 15 | `a source on setRn whose row J is V, and a level is 0 to 15` |
| `Start` on `pitchBuzzer`, row J shape V > 15 | `a source on setRn whose row J is V, and the target is 0 to 15` |
| `Start` on a pitch target, row J level V > last key K of the level part (3.10.4) | `a source on setRn whose row J is V, and a key is 0 to K` |
| `Start` on `pitchBuzzer`, row J shape V > last key K of the shape part | `a source on setRn whose row J is V, and a key is 0 to K` |
| `Start` on a pitch target, level part 0, row J level V > last level K of its detune (3.10.3) | `a source on setRn whose row J is V, and the detune has levels 0 to K` |
| `Start` on a pitch target, level part above 0, row J level maps to V > last level K of its detune | `value 0 of row J maps to V on setRn, and the detune has levels 0 to K` |
| `Start` on `pitchBuzzer`, row J shape maps to V > 15 | `value 1 of row J maps to V on setRn, and the target is 0 to 15` |
| `Start` on a pitch target, level K at entry I outside 0 to 16,383 | `level K of the source is entry I of the scale, and a scale has entries 0 to 16383` |
| Copy from frame on setRm (3.8.4). Row N sets Rn to V > last key K of part i | `row N sets Rn to V, which copy from frame on setRm reads, and a key is 0 to K` |
| Copy from frame on setRm. Row N sets Rn to K mapping through part i to V > M | `row N sets Rn to K, which maps to V on setRm, and the target is 0 to M` |
| `Start` on nonempty source, F outside 0 to R - 1 | `the source has R rows and the cut begins at row F` |
| `Start` on nonempty source, L outside 0 to R - 1 | `the source has R rows and the cut ends at row L` |
| `Start` on nonempty source, L < F | `a cut of rows F to L: a cut ends at or after the row it begins at` |
| Mapping `Change` part i, source row J key V > K | `a source on setRn whose row J is V, and a key is 0 to K` |
| Mapping `Change` part i, source row J maps to V > M | `value i of row J maps to V on setRn, and the target is 0 to M` |
| Level part `Change`, source row J level V > last key K (3.10.7) | `a source on setRn whose row J is V, and a key is 0 to K` |
| Shape part `Change`, source row J shape V > last key K | `a source on setRn whose row J is V, and a key is 0 to K` |
| Detune or level part `Change`, level part 0 after it, source row J level V > last level K | `a source on setRn whose row J is V, and the detune has levels 0 to K` |
| Detune or level part `Change`, level part above 0 after it, source row J level maps to V > last level K | `value 0 of row J maps to V on setRn, and the detune has levels 0 to K` |
| Shape part `Change`, source row J shape maps to V > 15 | `value 1 of row J maps to V on setRn, and the target is 0 to 15` |
| Note, detune or level part `Change`, level K at entry I outside 0 to 16,383 | `level K of the source is entry I of the scale, and a scale has entries 0 to 16383` |
| Cut `Change` with F < 0 | `a cut of rows F to L: a cut begins at row 0 or after it` |
| Cut `Change` with L < F | `a cut of rows F to L: a cut ends at or after the row it begins at` |
| Cut `Change` on nonempty source, F outside 0 to R - 1 | `the source has R rows and the cut begins at row F` |
| Cut `Change` on nonempty source, L outside 0 to R - 1 | `the source has R rows and the cut ends at row L` |
| Sync length D outside 1 to 16 for voice V | `a sync length of D for voice V: a sync is 1 to 16 steps` |
| Claim on explicit timer already owned by tune | `a claim of a timer the tune has already` |
| `Start` on a host-owned explicit timer at this row | `a start on a timer the host has` |
| `Change` on a host-owned explicit timer at this row | `a change on a timer the host has` |
| `Stop` on a host-owned explicit timer at this row | `a stop on a timer the host has` |
| Restore of a host-owned explicit timer at this row | `a restore of a timer the host has already` |
| Valid repeat row. Tune owns explicit Timer X after the last row, host before repeat | `the tune has Timer X after the last row, and the host before the repeat row` |
| Valid repeat row. Host owns explicit Timer X after the last row, tune before repeat | `the host has Timer X after the last row, and the tune before the repeat row` |

The check follows the kept values and the owner of each timer from row 0
(1.7, 1.10). A second claim or a second restore leaves the owner as it
was. The rate of a timer is that of the prescaler and count kept after the
row. For a tune that repeats and has no error so far, the check then goes
through the rows of the loop, with the values kept across the wrap (4.5).
A change is checked there against the starts with those values.

A deferred start on a timer with a start since its last `Stop` or restore
replaces the kept values before the switch (3.5.1). Up to the next `Stop`,
restore or start that is not deferred, a field that a `Change` leaves out
can then also have the value kept before the deferred start or, once a
`Change` has set the field, that of the deferred start. The rate is the
highest one of these values.

- A start is checked with its source, its cut, and the target, parts, note
  and detune kept after its row.
- A change of the parts of registers or of the cut is checked against
  every start on its timer, earlier or later. For the parts, only the
  changed ones are replaced (3.6.5). A cut is checked against each source
  (3.7.1), and one below row 0 is an error on any timer.
- A change of the note, the detune, the level part or the shape part is
  checked against the effects that its timer can run at its row (3.10.7).
- Copy from frame is checked as a source of one row, with the values of
  3.8.4.

**1.12 The order of the report.** An empty multi is reported first, and
then the errors of each tune, in number order. In the check of a multi
each line of a tune starts with `tune N: `. The prefixes below are added
to it, one after another. A name in a prefix is on one line, with these
characters escaped.

| Report field | Line feed | Carriage return |
|---|---|---|
| NAME | `\n` | `\r` |

**Per tune**

1. Check rate, empty table, row count above 1,048,576, then repeat row.
   Then check the period and the octave of the tone scale, and those of
   the buzzer scale. Prefix lines with `tone scale: ` or `buzzer scale: `.
2. Visit transformations in number order (1.9). Prefix lines with
   `transformation P, NAME: ` (number and escaped name). Check entry
   count, then entries outside 0 to 255 in key order. Visit detunes in
   number order. Prefix lines with `detune A, NAME: `. Check entry count.
3. Visit rows in order. Prefix lines with `row N: `. Use the tune
   number for N in the tune prefix and row number here.
4. For a repeat row in 0 to R - 1, and where steps 1 to 3 have no line,
   visit the rows of the loop with the values kept across the wrap
   (1.11). Prefix lines with `row N, after the wrap: `. Leave out step 4
   of the row. Visit the loop again until a visit has a line, or ends
   with the same effects and waiting starts (1.11, 3.10.7) as it began.
5. For repeat rows in 0 to R - 1 check explicit timers A to D for
   ownership mismatch at wrap.

**Per row**

1. Check registers R0 to R13.
2. Check timers A to D with a `Start` or `Change` as below. Prefix
   lines with `Timer X: ` (X is the timer letter).
3. Check sync lengths outside 1 to 16, voices A to C.
4. For each explicit timer claimed, used or restored, A to D, apply
   the same timer prefix. Check duplicate claim, operation under
   host ownership, then duplicate restore.

**Per timer**

1. Report an empty `Change`. For `Start` check source 0 to S, then
   missing kept target, prescaler and count in order. On a pitch target
   (3.10.1) then check missing kept note and detune, an absent scale,
   and source 0.
2. Check supplied count, note and detune in order.
3. Check rate on every `Start` and on `Change` supplying prescaler
   or count. Skip unless both are kept and count is in 0 to 255.
4. For `Start` with source 0 to S and kept target, check source below.
   Skip source 0 on a pitch target.
5. Check parts outside 0 to G in R0 to R13 order, then the level part and
   the shape part. Skip value checks through invalid parts.
6. For a `Change` of parts of registers visit each distinct combination of
   source, target and parts started on this timer with matching width,
   except on a pitch target. In source row order check keys above the last
   key and mapped values above the register maximum.
7. For a `Change` of the note, the detune, the level part or the shape
   part visit the effects in the list of 3.10.7 with matching width, once
   for each of these checks.
   - (a) Where it sets the detune or the level part, visit each distinct
     combination of source, target, detune and level part. In source row
     order check levels above the last key, if it sets the level part, and
     mapped levels above the last level of the detune.
   - (b) Where it sets the shape part, visit each distinct source on
     `pitchBuzzer`. In source row order check shapes above the last key
     and mapped shapes above 15.
   - (c) Where it sets the note, the detune or the level part, visit each
     distinct combination of source, target, note, detune and level part.
     Check entries outside the scale as for a `Start`.
8. For a cut `Change` check F below 0, then L below F. For each
   distinct nonempty source started on this timer check F then L
   against 0 to R - 1.

In steps 6 to 8 consider only starts with source 0 to S and a kept
target, and skip source 0 on a pitch target. Visit combinations or
sources in first start order. Prefix their errors with `start of row Z: `
using that first start's row Z.

**Source checks for step 4**

1. Check for an empty table, then check the repeat row.
2. Check widths outside 1 to 3, inconsistent widths, then width
   mismatch with the target.
3. Check negative values in row order.
4. If all width checks pass, check identity values above the register
   maximum or keys above the last key, then mapped values above the
   register maximum, in row order. A pitch target has these checks in
   place of them, each in row order.
   - (a) Levels and shapes above 15, or else above the last key of their
     part.
   - (b) Mapped levels above the last level of the detune.
   - (c) Mapped shapes above 15.
   - (d) Entries outside the scale, once for each distinct level of the
     source, at its first row.
5. For a nonempty source, check F, then L, against 0 to R - 1, then
   check L below F.

For copy from frame, 3.8.4 defines the rows and their order. Within each
check the values of a source row are visited from index 0.

A negative value is reported once, and the later checks skip it. A
transformation is looked up only where it has 1 to 256 entries, and only
with a key it has: a higher key is reported. An entry is compared with the
maximum of the register, the last level of the detune or 15 only where it
is 0 to 255.

A level or a shape above 15 is reported once too. A detune is looked up
only where its number is 1 to B and it has 1 to 16 entries, and only with
a level it has. The entry of a level is checked only for a note of 0 to
16,383.

---

## 2. The registers

**2.1** A row can set R0 to R13, the sound registers of the YM2149, each
from 0 to its maximum in this table. A value outside that range is an
error (1.11). R14 and R15 are the I/O ports of the chip and belong to the
host.

| Register | Field | Maximum |
|---|---|---|
| R0 | Tone period A, low byte | 255 |
| R1 | Tone period A, high four bits | 15 |
| R2 | Tone period B, low byte | 255 |
| R3 | Tone period B, high four bits | 15 |
| R4 | Tone period C, low byte | 255 |
| R5 | Tone period C, high four bits | 15 |
| R6 | Noise period | 31 |
| R7 | Mixer, six bits | 63 |
| R8 | Volume A | 31 |
| R9 | Volume B | 31 |
| R10 | Volume C | 31 |
| R11 | Envelope period, low byte | 255 |
| R12 | Envelope period, high byte | 255 |
| R13 | Envelope shape | 15 |

**2.2 Periods.** A tone period has twelve bits and the envelope period
sixteen, each in two registers. A row can set one of the two and leave the
other as it is (1.6).

**2.3 Volume.** The level of a voice is bits 3 to 0 of R8, R9 or R10.
With bit 4 set, a value of 16 to 31, the level is that of the envelope.

**2.4 Mixing.** A set bit in R7 silences an input of the mixer.

| Bit | Input |
|---|---|
| 0 | Tone A |
| 1 | Tone B |
| 2 | Tone C |
| 3 | Noise A |
| 4 | Noise B |
| 5 | Noise C |

Bits 7 and 6 of R7 are the directions of the I/O ports and belong to the
host. Each write of R7, by a frame (4.4) or a tick (3.1.1), sets bits 5 to
0 and keeps those two as they are.

**2.5 Envelope shape.** Each write of R13 restarts the envelope, also with
the same shape. A row that sets R13 therefore always writes it, except
where copy from frame leaves the write to the ticks (3.8.3). Each tick of
`setR13` writes it too, with the mapped value (3.1.1, 3.6.4). A row that
starts the timer of such an effect writes it with that start (4.3.1).

---

## 3. The effects

### 3.1 The targets

**3.1.1** Each tick writes one row of the source to the registers of the
target. Value i of the row goes to register i in this table, through the
part of the mapping for that register (3.6). The last four are pitch
targets, whose rows have a level in place of a period (3.10).

| Target | Number | Registers in source order | Width |
|---|---|---|---|
| `setR0` to `setR13` | 0 to 13 | Rn | 1 |
| `setToneA`, `setToneB`, `setToneC` | 14 to 16 | R0 R1, R2 R3, R4 R5 | 2 |
| `setVoiceA`, `setVoiceB`, `setVoiceC` | 17 to 19 | R0 R1 R8, R2 R3 R9, R4 R5 R10 | 3 |
| `setEnvelope` | 20 | R11 R12 | 2 |
| `setBuzzer` | 21 | R11 R12 R13 | 3 |
| `setNoiseA`, `setNoiseB`, `setNoiseC` | 22 to 24 | R6 R8, R6 R9, R6 R10 | 2 |
| `syncToneA`, `syncToneB`, `syncToneC` | 25 to 27 | R0 R1, R2 R3, R4 R5 | 2 |
| `syncVoiceA`, `syncVoiceB`, `syncVoiceC` | 28 to 30 | R0 R1 R8, R2 R3 R9, R4 R5 R10 | 3 |
| `pitchToneA`, `pitchToneB`, `pitchToneC` | 31 to 33 | R0 R1, R2 R3, R4 R5 | 1 |
| `pitchBuzzer` | 34 | R11 R12 R13 | 2 |

`setR7` keeps bits 7 and 6 of the register (2.4). The three voices share
one noise period, so the last write of R6 sets it for all of them. Bit 4
of a volume selects the envelope (2.3).

A player chooses the order of the writes within a tick, with three
exceptions.

- Between two writes of a tick, the tone period of a voice must not be
  below both the old one and the new one. The wave would flip early
  (3.9.2), and the note would be too high. A player can write 15 to the
  high bits, then the new low byte, and then the new high bits. The first
  of these writes may be left out if every row of the source has the same
  high bits, and with copy from frame (3.8). On a pitch target the period
  before must have the same high bits too, because a new note can change
  them.
- `setBuzzer` and `pitchBuzzer` write the envelope period before the
  shape, because the shape restarts the envelope (2.5).
- A *sync target*, `SetTone` or `SetVoice` with `sync` set, writes the
  period in the five writes of 3.9.1. `SetVoice` writes the volume last.

**3.1.2** The numbers follow the order of the table, and within a group
voice A comes first. The number of `setRn` is the number of its register.
Numbers 35 to 127 are reserved (8.2).

### 3.2 The sources

**3.2.1** A source has a name, for display and reports, and a table of
rows (1.4). Every row has the same number of values, 1 to 3. This is the
width of the source, and it is equal to the width of each target that
reads the source (1.11).

**3.2.2** The values of a source must fit the registers they are written
to, the keys of a transformation, or the levels of a detune (1.11). A
check reads every row of the source for this, at each start and for each
change of the mapping, the note or the detune on that timer (3.6.5,
3.10.7).

**3.2.3** Several timers can play one source. Each has a separate place in
it and a separate cut.

### 3.3 The rate

**3.3.1** The prescaler divides the 2,457,600 Hz clock of the timer. The
timer counts down from its count at that divided clock, and ticks when it
reaches zero. For count C the rate in ticks per second is
`2,457,600 / (divisor × counted(C))`.

**3.3.2** The control register of the MC68901 has a code for each
prescaler. Code 0 stops the timer.

| prescaler | divides by | control code |
|---|---|---|
| `BY_4` | 4 | 1 |
| `BY_10` | 10 | 2 |
| `BY_16` | 16 | 3 |
| `BY_50` | 50 | 4 |
| `BY_64` | 64 | 5 |
| `BY_100` | 100 | 6 |
| `BY_200` | 200 | 7 |

**3.3.3** The count C is a byte, 0 to 255 (1.11). `counted(C)` is the
number of steps in a period: C for 1 to 255, and 256 for 0.

**3.3.4** The slowest rate is 48 ticks per second, with count 0 and
divisor 200. A rate above 125,000 is an error (1.11). Count 1 with divisor
4 would be 614,400, for example.

Note: at 125,000 ticks per second an 8 MHz 68000 has 64 cycles for each
tick. It needs all of them to enter the interrupt (44) and to leave it
(20).

**3.3.5 Running timer.** A new count is used from the next period on. A
new prescaler applies at once, to the rest of the current period, unless
`timerReset` restarts the period (3.4.1).

**3.3.6** This document leaves the writes to the MC68901 to the player,
among them the order of count and prescaler, and the writes for a claim or
a restore (4.3, 8.4).

### 3.4 The two resets

**3.4.1 `timerReset`** restarts the period of the timer. The timer stops
before its count and prescaler are written (4.3), and then starts with a
full period. With the flag clear a running timer continues its current
period (3.3.5). A stopped timer starts with a full period in both cases.

**3.4.2 The place** of a timer is the number of the source row it reads
next. It is 0 before the first frame (4.1). Ticks move it (5.2), and so
does step 4 of a `Start` or `Change` (4.3). A `Stop` leaves it as it is.

**3.4.3 `placeReset`** moves the place to the first row of the cut, which
is row 0 for the whole table. With the flag clear the place becomes the
old place modulo the length of the new source, or the first row of the cut
where that result is outside the cut.

A clear flag therefore continues a wave where it was. Between two sources
of equal length the place stays the same, as long as it is inside the cut.
A square wave of two rows then keeps its rhythm across a `Start`, if the
rate stays the same and the timer is not reset. Where the new source is
shorter the place wraps: place 5 becomes 1 in a source of four rows.

### 3.5 A deferred start

**3.5.1** A deferred `Start` lets the current source play to the end of
its cut first. On a running timer the start is saved as *pending*, with
the values kept after its row (1.7).

**3.5.2** The timer plays on from its place P to the last row L of the
current cut. The tick that plays row L performs the saved start, in place
of a repeat (5.2 step 4).

**3.5.3** The saved start applies its resets as any other (3.4). With
`placeReset` clear the place is (L + 1) modulo the length of the new
source, or the first row of the new cut where that is outside the cut.

This table has the first row that plays, for an old source of R rows, a
new one of R' rows and place P at the frame. Both play their whole table,
so L + 1 is R.

| R | R' | at its frame, `placeReset` clear | deferred, `placeReset` clear | either, `placeReset` set |
|---|---|---|---|---|
| 2 | 2 | P | 0 | 0 |
| 4 | 4 | P | 0 | 0 |
| 16 | 4 | P modulo 4 | 0 | 0 |
| 4 | 3 | P modulo 3 | 1 | 0 |
| 2 | 4 | P | 2 | 0 |
| 4 | 16 | P | 4 | 0 |

**3.5.4** On a stopped timer a deferred start is performed at once.

**3.5.5** A timer has at most one pending start.

| Event | Pending start |
|---|---|
| `Stop`, or a `Start` that is not deferred | Dropped |
| Another deferred start while running | Replaced |
| `Change` | Kept. The change updates the kept values and the running effect (1.7, 4.3). A new cut moves the switch to the last row of that cut. |
| Wrap (4.5) or end (4.6) | Kept |

### 3.6 Transformations and mappings

**3.6.1 A transformation** is a lookup table with a name. It has E
entries, 1 to 256, each a value of 0 to 255 (1.11). A value of a source is
the *key*: key k selects `entries[k]`. The *last key* is E - 1. The name
is for display and reports, and two transformations are equal only where
their names are equal too.

**3.6.2 Parts.** A *part* selects what happens to the values for one
register, or on a pitch target to the levels or the shapes (3.10.4). Part
0 is the *identity*, which leaves a value as it is. Part n is
transformation n (1.9). A transformation whose entry k is k for every key
writes the same values as the identity, but still allows only the keys it
has.

**3.6.3 A mapping** sets the parts that it lists: those of registers, the
level part and the shape part. Every part is 0 until a row sets it. A
`Start` uses the parts kept after its row (1.7). A `Change` of the mapping
applies from the next tick on, and leaves the source, target, rate, cut
and place as they are (4.3).

For example, a pending start has part n for R8, and a `Change` then sets
R8 to part 0. The ticks use the identity until the switch, and part n
after it. A later start that leaves R8 out uses part 0, the part kept
last.

**3.6.4 At a tick.** A tick writes each value k of the source row through
the part of its register: k itself for the identity, and `entries[k]` for
a transformation. Parts of registers outside the target are not used. The
values that a row of the tune sets are written as they are, without a
lookup.

The order of the writes is that of the target (3.1.1). `setR7` keeps bits
7 and 6, and each write of R13 restarts the envelope (2.4, 2.5).

**3.6.5 Checking mappings.** The check reads every row of a source, also
those outside the cut. A start is checked with its source, and with the
target and parts kept after its row. A changed part of a register is
checked against every start on the same timer, earlier or later (1.11,
1.12), and a changed level part or shape part as in 3.10.7.

A part is at most the number of transformations. Through the identity a
source value must fit the register. Through a transformation it must be a
key, and the entry must fit the register. The key itself can be higher
than the maximum of the register.

These transformations scale a fixed volume. `V15` keeps the level and `V0`
writes silence.

| Transformation | Keys k | Entry |
|---|---|---|
| `Vn` | 0 to 15 | `floor(k * n / 15)` |

| part | key 12 | key 15 |
|---|---|---|
| the identity | 12 | 15 |
| `V15` | 12 | 15 |
| `V10` | 8 | 10 |
| `V5` | 4 | 5 |
| `V0` | 0 | 0 |

**3.6.6 Uses (informative).**

- **One sample for three voices.** `setR8`, `setR9` and `setR10` play the
  same source, each through a table that scales its level or converts
  bytes to a fixed volume.
- **A fade.** Each frame changes to a table with lower levels. The next
  tick uses them, at the same rate and place. The entries have the
  envelope bit clear (2.3).
- **Volume without pitch.** On `setVoiceA`, `Vn` on R8 alone scales the
  volume as on `setR8`, and the identity on R0 and R1 keeps the pitch
  changes of the source.

### 3.7 Cuts

**3.7.1 A cut** is the part of a source that plays, from its first row F
to its last row L. In a source of R rows, 0 ≤ F ≤ L < R (1.11). A
`Start` without a cut plays the *whole table*, 0 to R - 1 (1.7). A
`Change` can replace the running cut. Two timers that play one source have
separate cuts (3.2.3, 4.3).

**3.7.2 The next row** is the one after the current, up to L. After L a
pending start comes first (3.5.2). Without one, a source that repeats
continues at its repeat row where that is inside the cut, and at F
otherwise. A source that plays once ends, and its timer stops (1.5).

**3.7.3 The place.** With `placeReset`, a `Start` or a `Change` sets the
place to F. With the flag clear a `Start` uses the modulo rule of 3.4.3,
and a `Change` leaves a place inside the new cut as it is and uses F for
any other.

**3.7.4 Uses (informative).**

- **A moving wave.** In a wave of 256 rows that repeats to 0, the cut 64
  to 95 loops over 32 rows. Each frame can move the cut or narrow it, at
  the same rate and mapping.
- **A shorter sample.** In a source that plays once, a lower L ends the
  sample there.
- **A shorter loop after the attack.** Lower L and keep the repeat row
  inside the cut.

[cut.json](tunes/cut.json) moves a cut over a triangle of 32 rows on
`setR8`. The cut begins as 0 to 15 on row 0 and moves two rows per frame
to 16 to 31. It then narrows to 16 to 23, and to 20 to 23.

### 3.8 Copy from frame

With *copy from frame* the ticks write the values that the rows of the
tune set, in place of the values of a source.

**3.8.1 Frame values.** The *frame value* of a register is the value a row
set last. It is 0 until a row sets it (rule 4). It is updated at step 4 of
a frame (4.4), and stays the same across the wrap.

**3.8.2 Source 0** selects copy from frame, in every tune (1.9). It acts
as a source of one row that repeats: its place is 0, its cut is 0 to 0,
and a pending start is performed at the next tick (3.5.2). Its width is
that of the target. The row has the frame values of the registers of the
target, in target order: R8 for `setR8`, and R0, R1 and R8 for
`setVoiceA`. The mapping applies as for any source, changes included
(3.6.4).

**3.8.3 Frame writes.** While copy from frame runs on a register, a row
that sets the register updates only its frame value (rule 1(e)). The next
tick writes it to the chip, through the mapping. This is also the case on
a row whose start synced the voice (3.9.5). On the row that stops the
effect, the frame writes the register itself again (6.2 d).

**3.8.4 Checks.** For the checks of 1.11 and 1.12 the source has one row.
The rows of the tune are visited in order, and in each row the registers
of the target in target order. The prefix of the line has the row of the
`Start` or `Change` (1.12), and its text has the row that sets the value.
Through the identity every value fits, since it is in the range of the
register already. Through a transformation, a key above the last key is an
error, and so is an entry above the maximum of the register.

**3.8.5 Uses (informative).** A sync buzzer uses `setR13`: each tick
restarts the envelope with the shape that the tune set last (2.5). With a
source of one row, a new shape would need another `Start`. With
`setBuzzer` the envelope period follows the tune too.
[copy-from-frame.json](conformance/tunes/copy-from-frame.json) has both,
and `setVoiceB` with a mapping.

<a id="square-sync"></a>

### 3.9 A sync

**3.9.1 The writes.** A *sync* restarts the square wave of a voice at a
chosen moment, with five writes to its tone period. A frame sync ends with
the period of the frame (3.9.3), and a sync at a tick or a start with the
period of the source, through the mapping (3.9.4, 3.9.5).

A *step* of the tone generator is 8 cycles of the chip clock, or 32 cycles
of an 8 MHz 68000 on an ST. The *sync length* n is 1 to 16 (1.6). All five
writes are needed at these times, also where an old or a new value is 0.

| Write | Time | Register | Value |
|---|---|---|---|
| 1 | Start of sync | Fine (R0, R2 or R4 for A, B or C) | 2 |
| 2 | Less than one step after write 1 | Coarse (R1, R3 or R5) | 0 |
| 3 | Exactly 2n steps after write 1 | Coarse | 15 |
| 4 | Less than one step after write 3 | Fine | New fine value |
| 5 | Less than one step after write 4 | Coarse | New coarse value |

**3.9.2 The steps (informative).** In Steven Tattersall's experimental
model ([YM2149
Sync-Square](https://clarets.org/steve/projects/2021_ym2149_sync_square.html),
2021), the tone generator increments a counter once per step. If the count
reaches or exceeds the period, the square wave flips and the count returns
to 0. Treat period 0 as 1.

| Writes | Period | Steps |
|---|---|---|
| 1 to 2 | Old coarse, fine 2 | 0 or 1 |
| 2 to 3 | 2 (flip every second step) | 2n - 1 or 2n |
| 3 to 4 | 3,842 (coarse 15, fine 2) | 0 or 1 |
| 4 to 5 | 3,840 + new fine | 0 or 1 |

On an ST, the square wave flips n times in the 2n steps between writes 1
and 3, regardless of the initial count or phase.

| Before write 2 | Steps at period 2 | Flips at period 2 |
|---|---:|---:|
| One step flips the wave and clears the count | 2n - 1 | n - 1 |
| One step leaves the wave unchanged and the count at 1 or more | 2n - 1 | n |
| No step | 2n | n |

At write 3 the count is 0 or 1. The temporary periods through write 5
exceed the count, so the wave does not flip again. Counting continues from
the resulting value at the new period.

Note: on an STE the CPU clock runs at 4.0053 times the chip clock. Thus 32
CPU cycles span 7.99 chip cycles. For about 0.27n% of initial phases, the
64n CPU cycles between writes 1 and 3 span only 2n - 1 steps, all after
write 2. The wave then flips n times if the count at write 1 was at least
1, or n - 1 times if it was 0. The earlier YMXS 0.13.1 sync used n steps
at period 0 and missed a step in about n * 0.13% of syncs at every count.

**3.9.3 At a frame.** The voices in `syncs` are synced in A to C order,
before step 1 of 4.4. A tick waits until the writes of one voice are done.
It can come between two voices.

- Where an effect runs on a period register of the voice at step 4 (6.2
  d), copy from frame included, the frame leaves the sync out (rule 1(f)).
  Only a sync target can sync that voice then (3.9.4, 3.9.5).
- Otherwise the sync has the length after this row (1.6). Its period is
  that of the row. For a register the row leaves out it is the frame value
  (3.8.1). Step 1 of 4.4 then skips the two period registers.

**3.9.4 At a tick.** A tick of a sync target syncs its voice at step 2 of
5.2, to the period of the source row through the mapping (3.1.1). Other
ticks wait until the five writes are done. `syncToneV` reads two values
and `syncVoiceV` three, also with copy from frame (3.8.2).

| Tick after frame step 4 | Sync length (1.6) |
|---|---|
| First, if the frame started the effect (6.2 e) | Current row |
| First, if an operation synced the voice at a start (3.9.5) | Current row |
| First, if a start was pending at step 4 (3.5) | Current row |
| First in all other cases | Previous row |
| Later ticks before the next frame | Current row |

Note: with copy from frame a new period is first written by the first tick
after the frame. Until then the voice has the old period, unless a sync at
a start wrote the new one already (3.8.3).

Note: hard sync is copy from frame on `syncToneA`. The timer sets the
moments of the restarts and the rows of the tune set the pitch. For a
restart at the same level each time, choose the sync lengths of the rows
as follows.

1. Count flips from the end of one sync's steps at period 2 to
   the end of the next's. Start the counter at 1, and for a period
   of 256 or more before the sync also at 0. Count each flip
   when it reaches the tune period between syncs. Add n flips for
   the next sync of length n. An even total restores the level, and
   the total must be even for both starts.
2. Normally a row's length applies from the second tick through
   the first tick after the next frame. Check the preceding sync
   length too. The second tick follows a sync at the previous
   row's length. If the timer starts a full period on this row,
   the first tick follows a start sync at the current length (3.9.5).
3. For fractional tick intervals test both floor and ceiling in whole
   steps. Allow the widest margin possible up to 5 steps either way.
   The 68000 finishes its current instruction before interrupt
   service. The longest instructions last about 5 steps.

**3.9.5 At a start.** A sync target is also synced where its timer starts
a full period, at step 5 of a `Start` or `Change` (4.3). The sync has the
length after the latest row of the tune (1.6). Its period is the one the
next tick writes: the source row at the place, through the mapping, and
the place stays where it is (3.1.1, 3.6.4). For copy from frame it is the
period of the row, with the frame value for a register the row leaves out,
as in 3.9.3.

The writes have the timing of a tick at the start of the period, and other
ticks wait until they are done. The first tick follows one period later.

Note: without this sync the voice would keep its old period until the
first tick.

**3.9.6 Uses (informative).** See `doc/conformance/tunes/`.

- `sync.json` syncs all three voices in one row. `syncToneA` and
  `syncToneC` use copy, C with a mapping. `syncToneB` uses two rows.
  A frame sync on A while Timer A runs there breaks rule 1(f).
- `sync-steps.json` copies on `syncToneA` with lengths 2, 8, 1 and 3
  on rows 1 to 4. Rows 0 and 4 sync B for 3 and 16 steps respectively.
  Row 4 also syncs C for 1 step. Row 5 sets C's length without sync.
- In `even-syncs.json` (version 11), read even syncs as length 2
  (json.md 2.4). Row 6 sets C's length to 2 without a sync. Include
  `"lengths":{"C":2}` and omit `s` on that row (7.4).

gwEm ([Alive 9](https://alive.atari.org/alive9/ymsamp.php), 2005) and
Tattersall describe the 1-step technique. Hard sync on a sync target
produces gwEm's sync square.

### 3.10 Pitch targets

On a *pitch target* a source row has a level in place of a period. The
period is an entry of a scale of the tune: the note of the timer plus the
entry of its detune for that level. One source can therefore play each
note with each detune.

**3.10.1 The targets.** A *level* is a number from 0 to 15, and a shape is
a value of R13 (2.1).

| Target | Period registers | Scale | Source row |
|---|---|---|---|
| `pitchToneA`, `pitchToneB`, `pitchToneC` | R0 R1, R2 R3, R4 R5 | Tone scale | Level |
| `pitchBuzzer` | R11 R12 | Buzzer scale | Level, shape |

Copy from frame on a pitch target is an error (1.11), because the rows of
a tune set registers and not levels (3.8).

**3.10.2 A scale** is a list of periods, with the entries 0 to 16,383.
Each octave of entries halves the period. A tune has two numbers for a
scale, and every entry follows from them.

| Field | Meaning | Values |
|---|---|---|
| `period`, tone scale | Period of entry 0, times 65,536 | 1 to 268,402,687 |
| `period`, buzzer scale | Period of entry 0, times 65,536 | 1 to 2,147,483,647 |
| `octave` | S, the number of entries in an octave | 128, 256, 512, 1,024, 2,048, 4,096, 8,192 or 16,384 |

Every player calculates the same entries, with integer divisions. The
first octave is 128 lines of n = S / 128 entries. Line j, from 0 to 127,
begins at P(j) and goes down by D(j) at each entry. Both are periods times
65,536, and P(0) is `period`.

    D(j) = (h × 45,303 + l × 45,303 / 65,536) / S
    P(j + 1) = P(j) - n × D(j)

Here h is P(j) / 65,536, and l is the remainder of that division. Entry i
of line j, from 0 to n - 1, and the same entry o octaves further have
these periods.

    v = P(j) - i × D(j)
    entry(o × S + j × n + i) = (v / 2^o + 32,768) / 65,536

Each product and each sum here is below 2^32. v is below 2^31, so v / 2^o
is 0 from o = 31 on. With 128 entries in an octave o goes up to 127.

Entry 0 is at most 4,095 in the tone scale and 32,768 in the buzzer scale,
and each entry is at most the one before it, so every period fits its
registers. Entry k differs by less than 0.8 from the curve
`period / 65,536 × 2^(-k / S)`.

Note: 45,303 is 8,388,608 × (1 - 2^(-1 / 128)), rounded down. So 128
lines halve the period, apart from the rounding.

**3.10.3 The note and the detune.** The *note* is an entry of the scale, 0
to 16,383. A *detune* has a name, for display and reports, and a list of 1
to 16 entries, each a whole number. Entry l is the distance of level l
from the note, so level l plays entry k of the scale.

    k = note + entries[l]

k is 0 to 16,383 too, and each mapped level (3.10.4) is one of the detune:
0 to E - 1 for a detune of E entries (1.11). A higher k is a shorter
period, and so a higher pitch.

A timer keeps a note and the number of a detune (1.7, 1.9). A `Start` uses
those kept after its row. A `Change` of one or both applies from the next
tick on, and leaves the source, target, rate, cut and place as they are
(4.3). Under an effect on another target it updates the kept values only.

**3.10.4 At a tick.** The level and the shape of a source row each go
through a part of the mapping (3.6.2) before the tick uses them.

| Part | Target | Value |
|---|---|---|
| *Level part* | `pitchToneA`, `pitchToneB`, `pitchToneC`, `pitchBuzzer` | Level |
| *Shape part* | `pitchBuzzer` | Shape |

For the mapped level l the tick writes the period p of entry k (3.10.3): p
modulo 256 to the first period register and p / 256 to the second. For a
tone the two writes have an order of 3.1.1. On `pitchBuzzer` the tick then
writes the mapped shape to R13, which restarts the envelope (2.5).

A pitch target leaves the parts of the registers out, and every other
target the level part and the shape part. The timer still keeps them
(1.7).

**3.10.5 At a frame.** A `Start` at its frame, and a `Change` with
`placeReset`, write a period too, as their last step (4.3). It is the
period of the source row before the place, with the note, the detune and
the level part of the next tick. The row before the place is row
place - 1. Where the place is the first row F of the cut, it is the last
row L if row F follows L (3.7.2), and otherwise row F itself. The period
registers are written as by a tick. The place stays as it is, and the
shape is left to the ticks.

A deferred start that a tick performs leaves this write out (3.5.2). The
registers then keep their values up to the next tick.

Note: without the write at the frame a voice would keep its old period
until the first tick.

**3.10.6 What a player can leave out.** A player can leave out the write
of a period that the registers have already. This is the case where the
mapped level, the note and the detune are those of the write before it,
and that was the last write to these registers (rules 1 and 2). The shape
is always written.

After a `Change` of the note, the detune or the level part, the row of the
last tick can have another period. A player can write that one at the
frame of the change, or leave its write out up to the first tick whose row
has another mapped level than the row before it. In a cut with a single
mapped level the period is then written at the frame.

**3.10.7 Checks.** The check reads every row of a source, also those
outside the cut. A start is checked with the note, the detune, the level
part and the shape part kept after its row. The levels and the shapes of a
source are 0 to 15, also with a part above 0. Through such a part each one
must be a key. The entry for a level must be a level of the detune, and
the entry for a shape 0 to 15.

A `Change` of the note, the detune, the level part or the shape part is
checked with each effect on a pitch target that its timer can run after
it. The check does not count ticks, so after a deferred start the effect
before it can still run. For each timer the check has a list of these
effects, in the order of their starts, and at most one *waiting* effect:
the last deferred start with the values of its row, which a `Change`
leaves as they are (3.5.5).

| Operation | List after it | Waiting effect after it |
|---|---|---|
| `Start` that is not deferred, or on a timer without a start since its last `Stop` or restore | This start | None |
| Any other `Start` | The list, and then the waiting effect | This start |
| `Change` of the note, the detune, the level part or the shape part | The list, and then the waiting effect, each with the values that the change sets | As before |
| `Stop` or restore | Empty | None |

The change is checked with each effect in the list after it. A start on
another target is left out of both. Before row 0 both are empty, and the
wrap leaves them as they are.

Note: a detune or a level part needs only the levels of the sources that
play with it. A check with every start on the timer, as for the part of a
register (3.6.5), would report a short detune where another source has
more levels.

**3.10.8 The example.** [pitch.json](conformance/tunes/pitch.json) has a
tone scale with `period` 250,478,592 and `octave` 512. Its first period is
3,822, and n is 4. The table has the calculation of some entries.

| Entry | o | j | i | D(j) | v | Period |
|---|---:|---:|---:|---:|---:|---:|
| 0 | 0 | 0 | 0 | 338,179 | 250,478,592 | 3,822 |
| 1 | 0 | 0 | 1 | 338,179 | 250,140,413 | 3,817 |
| 4 | 0 | 1 | 0 | 336,353 | 249,125,876 | 3,801 |
| 512 | 1 | 0 | 0 | 338,179 | 250,478,592 | 1,911 |
| 1,522 | 2 | 124 | 2 | 172,793 | 127,636,886 | 487 |
| 1,536 | 3 | 0 | 0 | 338,179 | 250,478,592 | 478 |
| 1,550 | 3 | 3 | 2 | 332,730 | 245,776,860 | 469 |

On row 0 Timer A starts source 1, levels 0, 1, 2 and 1, on `pitchToneA`
with both resets. The note is 1,536, and detune 1 has the entries -14, 0
and 14. The place is 0, so the frame writes the period of row 3, and the
first tick that of row 0.

| Timer A | Source row | Level | Entry | Period | R1 | R0 |
|---|---:|---:|---:|---:|---:|---:|
| Frame 0 | 3 | 1 | 1,536 | 478 | 1 | 222 |
| Tick 1 | 0 | 0 | 1,522 | 487 | 1 | 231 |
| Tick 2 | 1 | 1 | 1,536 | 478 | 1 | 222 |
| Tick 3 | 2 | 2 | 1,550 | 469 | 1 | 213 |
| Tick 4 | 3 | 1 | 1,536 | 478 | 1 | 222 |

On row 2 Timer C starts source 3, rows (0, 8) and (1, 12), on
`pitchBuzzer`. The buzzer scale has `period` 15,654,912 and `octave`
1,024, the note is 1,024, and detune 4 has the entries 0 and 1,024.

| Timer C | Source row | Level | Entry | Period | R12 | R11 | R13 |
|---|---:|---:|---:|---:|---:|---:|---:|
| Frame 2 | 1 | 1 | 2,048 | 60 | 0 | 60 | - |
| Tick 1 | 0 | 0 | 1,024 | 119 | 0 | 119 | 8 |
| Tick 2 | 1 | 1 | 2,048 | 60 | 0 | 60 | 12 |

[pitch-mapping.json](conformance/tunes/pitch-mapping.json) has level parts
and shape parts. On row 4 Timer A plays the levels 0, 1, 2, 3, 4, 3, 2 and
1 with a detune of three entries. Level part 3 maps the levels 0 to 4 to
0, 0, 1, 2 and 2. Timer C plays the rows (0, 0) and (1, 1) on
`pitchBuzzer` with note 1,024, level part 1 and shape part 6. Both levels
map to 1, so each tick writes the period of entry 2,048. The shapes map to
10 and 14.

**3.10.9 Uses (informative).**

- **A vibrato.** The levels of a source go up and down around the note,
  and each detune is another width. A row with a new note needs only the
  field `note`. [vibrato.json](tunes/vibrato.json) plays four notes with
  one start (json.md 10.4).
- **A chord.** At 512 entries an octave, a detune of 0, 171 and 299 has a
  major third and a fifth. A source of the levels 0, 1 and 2 plays the
  three notes in turn, as on Timer B in `pitch.json`.
- **A narrower vibrato.** A level part maps the levels to ones nearer to
  the note, and part 0 brings the full width back. The source and the
  detune stay as they are.
- **Other shapes.** With another shape part the same source on
  `pitchBuzzer` plays other shapes of the envelope.

---

## 4. What a frame does

**4.1 Before the first frame** the player performs these steps in order.

1. Claim implicit timers only (1.10). The host retains explicit
   timers until claimed (4.7).
2. Stop each claimed timer. Clear pending starts (3.5).
3. Set every tune timer's place to 0 (3.4.2).
4. Select row 0. The sound registers keep their values until a row sets
   them.

Note: the host can use the operating system's 200 Hz clock while
it owns Timer C.

**4.2 A frame** is one call by the host. The player completes each step
before the next, and goes through the timers in A, B, C, D order.

1. If ended (4.6), report -1 and return.
2. Read the current row.
3. Apply all claims (4.7), then all timer operations (4.3).
4. Perform frame syncs and register writes (4.4).
5. Apply all restores (4.7). At the last row of a play-once tune
   mark the tune ended (4.6). Otherwise select the next row (1.5).
6. Report 0.

**4.3 The three operations.** The player leaves a timer outside the tune,
and its registers, as they are (1.10). A `Stop` on such a timer breaks
rule 3, except at the repeat row (3(a)). On a timer of the tune, a `Start`
or `Change` updates the kept values at its frame (1.7).

**Stop.** The timer stops, its source is disconnected and any pending
start is dropped. The place stays as it is (3.4.2). The timer is then idle
until a `Start`. If the target has R13, the timer stops after the
operations of the other timers in that frame (4.3.1).

**A deferred start on a running timer.** The start becomes the pending
start, in place of any other. It is saved with its source, its cut, its
resets and the values kept after this row. The effect plays on until the
switch, which performs the saved start once (5.2 step 4). The kept values
are updated at the frame only.

**A start, at a frame or at the switch.** The timer has no pending start
from here on. The target, prescaler, count, parts, note and detune are
those kept after the row of the `Start` (1.7).

1. If `timerReset` is set, stop the timer.
2. Connect source, target, mapping, cut, note and detune (3.6, 3.7,
   3.10.3). Ticks use them from this step (5).
3. Write prescaler and count. Start a full period if stopped,
   otherwise continue the current period (3.3.5).
4. With `placeReset` set use the cut's first row. Otherwise use place
   modulo new source length, or the first row if outside (3.4.3).
5. If step 3 started a full period on a sync target, sync the voice
   (3.1.1, 3.9.5).
6. At a frame, on a pitch target, write the period of the source row
   before the place (3.10.5).
7. At a frame whose row sets R13, if step 3 started a full period on a
   target with R13, restart the envelope (4.3.1).

**Change.** A pending start stays pending (3.5.5). On an idle timer a
change updates the kept values only. On a running timer it has these
steps.

1. Apply step 1 of `Start`.
2. Replace only supplied mapping parts, cut, note and detune.
3. If prescaler, count or `timerReset` is set, apply step 3 of
   `Start`. A field that the change leaves out has the value of the
   running effect: that of its `Start`, or of the last `Change` since
   the effect began.
4. Apply steps 4 and 5 of `Start` in order. If `placeReset` is set,
   apply step 6 too. Then apply step 7.

This version leaves open whether a tick can come between these steps, or
between them and 4.4 (8.5).

**4.3.1 The envelope at a start and a stop.** The targets with R13 are
`setR13`, `setBuzzer` and `pitchBuzzer`. The envelope runs on between two
writes of R13, so the time between them is the length of a ramp.

If a row sets R13 and changes the timer that writes it, the player writes
R11, R12 and R13 of the row at that change, those that the row sets. The
register writes of the frame leave these three out (4.4). Under copy from
frame they have new frame values too (3.8.1).

- **Start.** R13 is written directly after the timer starts. The first
  tick follows one period later.
- **End.** The effect ends at a `Stop`, or at a `Start` on a target
  without R13. The three are written directly after the last tick.

A row can stop such an effect and start another one on R13. The ticks of
the first go on until that start. If the row has only the stop, they go on
until the other timers of the row have their operations.

A voice that leaves the envelope in the same row leaves it before R13 is
written, and one that joins the envelope joins it after that. The player
writes R8, R9 and R10 before R11, each if the row sets it without the
envelope, and directly after R13, each if the row sets it with the
envelope. The register writes of the frame repeat them (4.4). A register
that was already under copy from frame is left for the ticks to write
(3.8.3).

Note: if the three were written with the other registers of the frame,
the last ramp would run on until then, past its end. If all volumes came
after R13, a voice that leaves the envelope would play the start of the
new ramp. If all came before it, a voice that joins the envelope would
play the end of the old one.

**4.4 The registers.** The frame syncs come first (3.9.3). The registers
that the row sets follow, in these groups. The order within a group is
free.

1. R0 to R5, skipping periods already written by a frame sync.
2. R6, R11 and R12.
3. R8, R9 and R10.
4. R7, preserving bits 7 and 6 (2.4).
5. R13, restarting the envelope even for a repeated value (2.5).

If R13 is already written (4.3.1), R11, R12 and R13 are left out.

Every register that the row sets has a new frame value (3.8.1). A register
under copy from frame is left for the ticks to write (3.8.3). Any other
effect on a register leaves the write of the frame in place, so a writer
avoids that combination (rule 1). A register that the row leaves out stays
as it is, except in a sync.

**4.5 The wrap.** A tune of R rows that repeats to row RR reads R rows on
its first pass, and R - RR rows in each loop after it (1.5). The wrap
itself changes no timer: settings, place, mapping, cut, pending start and
kept values stay the same. The claims and restores of the rows are
performed on every pass (4.7). Rules 1(d) and 3(a) are about the repeat
row.

**4.6 The end.** A tune that plays once reports 0 on frames 0 to R - 1,
and -1 from frame R on. The registers, timers, effects, pending starts and
kept values stay as they were (1.7). A timer that still runs is then for
the host to stop (8.6).

**4.7 Claims and restores.** Both leave the place and the kept values of
the timer as they are (1.7). The writes to the MC68901 are left to the
player (8.4).

- **Claim (step 3).** The tune has the timer from here on, idle and
  without a pending start. Its interrupts are ticks of the tune (5).
- **Restore (step 5).** The timer stops, any pending start is dropped, and
  the host has the timer again. An effect that ran until the restore still
  counts as running at step 4 (6.2).

Note: a player can save the settings of the host at the claim and write
them back at the restore. The interrupts of the host then continue at its
rate and in its handler.

---

## 5. What a tick does

**5.1** A *tick* is an interrupt of a timer that the tune owns (4.7). It
comes once a period (3.3.1).

**5.2** A tick of a running effect has these steps, in order.

1. Read the source row at the place.
2. Apply the mapping and write the target registers (3.6.4, 3.1.1). On a
   pitch target write the period of the mapped level, and on `pitchBuzzer`
   then the mapped shape (3.10.4).
3. Advance to the next row under the cut and return if one exists.
   At L a pending `Start` prevents a repeat (3.7.2).
4. At L with a pending start, set the place to L + 1 and perform the
   saved start (4.3). Otherwise stop the timer at place L. The last
   register value persists until rewritten. A later start with
   `placeReset` clear uses L modulo the new length, adjusted for its
   cut (3.4.3).

**5.3** A tick reads a source, and only a frame reads a row of the tune.
Where the effect continues, a tick leaves the registers of the timer as
they are, and the next period has the count set last (3.3.5).

**5.4** Only a `Start` makes an idle timer run. A `Change` leaves it idle
(4.3).

---

## 6. The rules a writer satisfies

**6.1** A tune without errors (1.11) can still play differently from what
its writer meant. Rules 1 to 4 prevent that. Rule 5 is about writes that
nobody hears. A breach of a rule is a warning (6.3, 6.5). The frames and
ticks of a tune with warnings are those of sections 4 and 5.

**6.2 Effect lifetime.**

- (a) An effect is *running* from step 2 of its `Start` (4.3). It ends at
  the first of these: a `Stop`, step 2 of another start, a restore (4.7),
  or the last tick of a source that does not repeat (5.2 step 4). A source
  has *run out* at that last tick. A pending start also ends a source that
  repeats (3.5.2). A `Change` leaves the effect running.
- (b) An effect runs on every register of its target, for any mapping and
  any width (3.1.1, 3.6.4).
- (c) A timer without a running effect is *idle*.
- (d) At step 4 of a frame (4.2) the effects that this row started are
  running, and those it stopped have ended. Restores follow at step 5. A
  pending start begins at step 4 of a tick (5.2).
- (e) The start row and the stop row of an effect are the rows with its
  `Start` and its `Stop`. For a pending start, the start row is the first
  row read after the switch.

**Rule 1. A row leaves a register alone while an effect runs on it.**

- 1(a) The rule is about step 4 of a frame. A write on the start row
  therefore breaks it. A write on the stop row is allowed, and sets the
  value after the effect (6.2 d).
- 1(b) Where another effect starts on that register on the stop row, the
  row leaves the register alone too.
- 1(c) R13 is exempt from 1(a) and 1(b): a frame can restart the envelope
  while ticks do. Rule 1(d) is also about an effect on R13.
- 1(d) Rule 1(a) also applies across the wrap (4.5). An effect that still
  runs there needs an operation on the repeat row: a `Stop` (3(a)), a
  `Start`, or a `Change` with a prescaler, a count or `timerReset`. Any
  other `Change` has the same warning as a row without one (6.3).
- 1(e) Copy from frame is exempt, because its ticks write the values of
  the rows (3.8).
- 1(f) A row leaves out the sync of a voice while an effect, copy from
  frame included, runs on one of its period registers at step 4 (3.9.3).

**Rule 2. Two timers that write one register are left to the writer.**

- 2(a) Each timer writes the register at its rate, and the ticks come in
  the order of their interrupts.
- 2(b) The value of the register then depends on that order, which only
  the writer can judge. The warning is on the row of the second start
  (6.5).

**Rule 3. Each `Start` has at most one `Stop` after it.**

- 3(a) On the repeat row a `Stop` is allowed on any timer, also before the
  first start.
- 3(b) A `Stop` is allowed after a source has run out (5.2 step 4).
- 3(c) A restore counts as a stop (4.7), so a `Stop` between a restore and
  the next `Start` breaks the rule.

Note: a repeat row that stops every effect has the same settings on each
pass.

**Rule 4. Copy from frame starts on registers that a row has set.**

- 4(a) The start row counts too. A register that is not yet set has the
  frame value 0, and the ticks write that through the mapping (3.8.1,
  3.6.4).

**Rule 5. A row leaves the period of a silent tone alone.**

- 5(a) The tone of a voice is *silent* where its bit in R7 is set (2.4) or
  its volume register is 0 (2.3). The noise is silent where each voice has
  its noise bit in R7 set or volume 0, and its period is R6.
- 5(b) The rule is about step 4 of a frame (6.2 d). The row that silences
  a voice therefore leaves its period out too. The row in which the tone
  sounds again sets the period, where it has changed.
- 5(c) The values of R7 and of the volumes are those that rows set. A
  value is unknown until a row sets it, from row 0 and again from the
  repeat row. It is unknown too from the start of an effect on the
  register, or from a pending start for it, until the first row after the
  effect that sets the register. An unknown value counts as heard.
- 5(d) An effect that runs on a register of the period breaks the rule
  too.
- 5(e) Row 0 and the repeat row are exempt, because they set up the chip
  for a pass. The last row of a tune that plays once is exempt, because it
  can silence the chip. A row that syncs the voice is exempt for its tone
  (3.9.3).

Note: a row without these writes is shorter in a file and faster in a
player. In the silence the tone generator goes on at the old period, so
the phase of the wave after it can differ, as it can between two starts
of one tune.

**6.3 The check** goes through the rows from row 0, and through timers A
to D in each step. It reports each warning as it finds it. For each timer
it follows the kept values (1.7), the effect and the pending start. A
timer begins without an effect and without a pending start. A start has
the values kept after the row it is on, also where it is performed later.

For an effect the check records the target, the source, the start row S
and the first idle row U, which is an estimate (6.4). A source that
repeats has no U until a deferred start ends it. At row N the effect runs
if N < U. The effect is *reckoned* where the check depends on an estimate:
where it has a U, or where step 1 set its S.

A *run* is the rows from S until the effect is removed, or until the last
row. When a run is closed, the check reports rule 1 for the writes that
step 3 counted (6.5).

These are the steps for each row N.

1. If the effect has run out and a start is pending, clear the slot
   and perform that start from the rule 4 checks below with S = N.
2. Process operations in timer order.
   - (a) `Start`. If deferred while running, replace the pending
     start, bound U (6.4) and finish this operation. Otherwise clear
     the slot. For copy report rule 4 for each target register unset
     through N, in target order (3.1.1). Report rule 2 once per other
     running timer sharing any target register. Close and remove the
     old run. Install with S = N and U from 6.4.
   - (b) `Stop`. Clear the slot. Close and remove any effect, even
     if idle. If absent report rule 3 except at the repeat row.
   - (c) `Change`. Update kept values only. Preserve the model,
     run and pending start.
3. For each running effect except copy, count N once if the row
   sets any target register from R0 to R12. For each voice in
   `syncs` from A to C report rule 1(f) for each timer running on
   either period register, including copy. Then count the row for rule
   5 as below. Finally for each restored timer clear the pending slot
   and close and remove its effect (4.7).

After the last row four steps follow.

4. Close remaining runs. Retain effects and pending starts.
5. For repeating tunes check effects running at the last row except
   copy. Report rule 1(d) if the repeat row omits the operation or
   uses `Change` without prescaler or count and with `timerReset` clear.
6. Report rule 5 for the tones of voices A to C and then for the noise:
   for each the rows that set its period, and then Timers A to D.
7. For a tune that repeats, do steps 1 to 4 once more for the rows from
   the repeat row on, with the kept values, the effects and the pending
   starts as they are. The row numbers count on after the last row.
   Report rules 1(a), 1(f) and 2 only. Leave out:
   - a breach that the first pass has on that row, for the same timers
     and the same voice;
   - an effect with a warning of rule 1(d);
   - for rule 2, an effect from an earlier row that this row ends with a
     `Stop` or a start that is not deferred.

For rule 5 the check has the values of R7 to R10 (5(c)). At each row it
updates them in this order.

- (a) At row 0 and at the repeat row, all four become unknown.
- (b) A register that the row sets has that value. The value is reckoned
  where the check still has an effect on the register, one that has run
  out (6.4). It is also reckoned where a deferred start has replaced an
  effect on the register, up to the next `Stop`, restore or start that is
  not deferred on that timer.
- (c) A register with a running effect or a pending start on it becomes
  unknown.

Then, unless the row is exempt (5(e)), the check goes through the tones
and the noise that are silent by these values. For each it counts N for
the rows if this row sets a register of the period, and for each timer
whose effect runs on one.

**6.4 The reckoning** estimates how long a source that plays once runs,
because the check does not count ticks. For a `Start` at row S, the
effect runs for F frames and is idle from row U on. W is the number of
rows in the cut, last - first + 1. D and C are the divisor and the count
kept after the row of the `Start` (1.7), which comes before row S where the
start was pending, and H is the rate of the tune. The division is an
integer division.

    F = (W × D × counted(C) × H + 153,600 + 2,457,599) / 2,457,600
    U = S + F

For example, four rows at divisor 4, count 100 and 50 Hz are F = 1. A
`Change` leaves U as it is.

A deferred `Start` at row N ends the running effect at the end of its cut,
which is at most W rows away (3.5.2). So U becomes the lower of U and
N + F, with the F of the running effect. A source that repeats has a U
from there on.

A warning that depends on the estimate (6.5) ends with
`, which rests on how long a source that plays once runs, reckoned from
its rate`.

Note: 153,600 is a sixteenth of 2,457,600, and allows for a start later
within a frame. Adding 2,457,599 rounds a part of a frame up.

**6.5 What a check reports.** Each warning is one line, with these
letters.

- X and Y are timers and V is a voice. N is the row of the operation, and
  for rules 2 and 4 the start row of X (6.2(e)). S is the start row and T
  the repeat row.
- K is the number of rows that break the rule, in one run for rule 1 and
  in the tune for rule 5. F is the first of them and L the last.
- Rn is a register of the target of X (3.1.1). For rules 1 and 1(d) it is
  the first of the target, also where the row sets a later one. For rule 2
  it is the first that Y writes too, and for rule 5 the first that belongs
  to the period, at row F.

The line ends with the suffix of 6.4 where it depends on an estimate: for
rule 1 where the effect of X is reckoned, for rule 2 where that of Y is,
and for rules 2 and 4 where step 1 of 6.3 performed the start. For rule 5
it depends on one where, in a counted row, the effect of X is reckoned, or
the tone or the noise is silent by a reckoned value alone.

A warning of step 7 of 6.3 has `, after the wrap` after its rows, as in
`row N, after the wrap: Timer X runs on Rn, and this row sets it`. The
rows are those of the tune.

| rule | condition | reported as |
|---|---|---|
| 1 | K = 1 | `row F: Timer X runs on Rn, and this row sets it` |
| 1 | K > 1 | `rows F to L: Timer X runs on Rn from row S, and K of them set it` |
| 1(f) | Sync on V at frame step 4. Use the first period register Rn in X's target. | `row N: Timer X runs on Rn, and this row syncs voice V: the frame leaves the sync to the effect` |
| 1(d) | X still running at wrap without the required operation at T (6.3 step 5) | `the tune repeats to row T, and Timer X runs on Rn when its last row has played: the wrap resumes with the timer running from the pass before` |
| 2 | X starts on Rn while Y runs on it | `row N: Timer X starts on Rn, where Timer Y runs: rule 2 leaves the order of two timers writing one register to the writer` |
| 3 | `Stop` with effect absent from model outside the repeat row | `row N: Timer X stops an effect this timer has not started` |
| 4 | Copy starts on setRm with Rn unset through N | `row N: Timer X starts copy from frame on setRm before a row sets Rn: its frame value is 0` |
| 5 | The rows, K = 1 | `row F: this row sets the tone period of voice V while it has volume 0 or its tone off` |
| 5 | The rows, K > 1 | `rows F to L: K of them set the tone period of voice V while it has volume 0 or its tone off` |
| 5 | Timer X, K = 1 | `row F: Timer X runs on Rn while voice V has volume 0 or its tone off` |
| 5 | Timer X, K > 1 | `rows F to L: Timer X runs on Rn in K of them while voice V has volume 0 or its tone off` |

For the noise, the lines of the rows have `the noise period while each
voice has volume 0 or its noise off`, and those of a timer end with
`while each voice has volume 0 or its noise off`.

Rules 1 and 2 are about an effect that runs, N < U (6.3), and so are the
lines of a timer in rule 5. Rule 3 is about an effect the check still has,
so a `Stop` after row U is allowed (3(b)). The lines of rule 1 come when a
run is closed, which can be after a warning for a later row. A row that
replaces an effect counts for the new run (1(a)).

The warnings of several tunes are in number order, each with `tune N: `
before it. A single tune has no such prefix, where an error does have it
(1.12).

**6.6 The example.** `doc/tunes/warnings.json` has eight rows at
50 Hz repeating to row 1. Both starts use `setR8`, divisor 200,
both resets and sources repeating to row 0.

| Row | Action |
|---|---|
| 0 | Set R7 to 56. Start Timer A, source 1 `square 15` (15, 0), count 100. |
| 1 to 4 | Set R8 to 12. |
| 2 | Start Timer B, source 2 `square 12` (12, 0), count 120. |
| 3 | Set R9 to 0. |
| 3 to 5 | Set R2 to 100. |
| 6 | Stop Timer C. |

The check reports these lines in order.

    row 2: Timer B starts on R8, where Timer A runs: rule 2 leaves the order of two timers writing one register to the writer
    row 6: Timer C stops an effect this timer has not started
    rows 1 to 4: Timer A runs on R8 from row 0, and 4 of them set it
    rows 2 to 4: Timer B runs on R8 from row 2, and 3 of them set it
    the tune repeats to row 1, and Timer A runs on R8 when its last row has played: the wrap resumes with the timer running from the pass before
    the tune repeats to row 1, and Timer B runs on R8 when its last row has played: the wrap resumes with the timer running from the pass before
    rows 3 to 5: 3 of them set the tone period of voice B while it has volume 0 or its tone off

Both runs are closed after the last row, A before B, so their lines come
after those of rules 2 and 3. The run of B includes its start row, row 2.
The repeat row, row 1, has no operation for either timer, so both have the
warning of rule 1(d). Row 3 silences voice B and sets its period in the
same frame, so it is the first row in the line of rule 5.

---

## 7. What a recorder reports

A *record* is a text of what a player does in each frame. Two players
that agree with this document write the same record for a tune, so a
comparison of records tests a player.

**7.1** A record is of one tune (1.2) and of section 4: the registers and
operations of each row. It leaves out the ticks and their writes, and the
writes of an operation: a sync at a start (3.9.5) and the period of a
pitch target (3.10.5).

**7.2 The record** is lines of JSON, one object a line: a header (7.3),
and then the frames (7.4). The keys are in the order below. Numbers are
decimal integers, and the other values `true`, `false` and `null`. Spaces
are only inside strings. Each line ends with byte 10, a line feed.

**7.3 The first line** is
`{"rate":H,"timers":[...],"sources":[...],"transformations":[...]}`. An
empty list is `[]`. The last three fields of this table follow them, in
this order, and only where the tune has a value for them.

| Field | Contents |
|---|---|
| `rate` | Tune rate H in frames per second |
| `timers` | Timers of the tune (1.10), in order `"A"` to `"D"` |
| `sources` | All sources in number order (1.9), each `{"rows":[...],"repeat":RR}` |
| `transformations` | All transformations in number order (1.9), each an array of entries in key order |
| `toneScale` | Tone scale (3.10.2), `{"period":V,"octave":E}` |
| `buzzerScale` | Buzzer scale, `{"period":V,"octave":E}` |
| `detunes` | All detunes in number order (1.9), each an array of entries in level order |

`rows` has the values of all rows of a source in one list, one to three a
row (3.2.1). For example, rows (200, 1) and (100, 2) are
`"rows":[200,1,100,2]`. RR is the repeat row, or `null` for a source that
plays once.

**7.4 The line of a frame** is `{"result":0,"w":{...},"e":{...}}` for each
row read. `w` and `e` are always there, as `{}` where empty. The other
fields of this table come between them, in this order, and only where they
have a value.

| Field | Contents |
|---|---|
| `"w":{...}` | Key by register number. Include each value set by the row, R7 limited to six bits (2.4, 4.4). |
| `"s":[...]` | Voices the row syncs, including syncs left to effects (3.9.3) |
| `"lengths":{...}` | Key by voice. Include each length above 1 after the row (1.6). |
| `"claims":[...]` | Timers the row claims: `claimRestore` 1 or 3 in a file |
| `"restores":[...]` | Timers the row restores: `claimRestore` 2 or 3 in a file |
| `"e":{...}` | Key by timer. Include operations on timers outside the tune (4.3). |

A record is not a tune file, and its fields differ from the columns of
one. A file has one column `claimRestore` for each timer (json.md 6.1). A
record has two lists of timers.

Voices are in the order `"A"` to `"C"`, timers `"A"` to `"D"`, and
registers `"0"` to `"13"` as numbers, so `"2"` comes before `"10"`.

The record has what the row sets, and so is the same for any timing of the
ticks (7.1). It includes a write to a register that an effect runs on
(6.1), and one that copy from frame leaves to the ticks (3.8.3). A
deferred start is in the line of the row that has it, with `deferred` true
also where the timer is idle.

`e` has one object for each operation.

| operation | object |
|---|---|
| `Start` | `{"start":{"target":"setRn","source":S,"prescaler":P,"count":C,"timerReset":B,"placeReset":B,"deferred":B,"mapping":M,"note":I,"detune":A,"first":F,"last":L}}` |
| `Change` | `{"change":{"prescaler":P,"count":C,"timerReset":B,"placeReset":B,"mapping":{...},"note":I,"detune":A,"first":F,"last":L}}` |
| `Stop` | `{"stop":{}}` |

The target is a name of 3.1.2. S is the number of the source, 0 for copy
from frame (1.9). P is the divisor of the prescaler (3.3.2), C the count
(3.3.3), and F and L are the first and last row of the cut (3.7). Each B
is `true` or `false` (3.4, 3.5). A part is 0 for the identity and n for
transformation n (3.6.3). I is the note and A the number of the detune
(3.10.3).

- `start` has every field, with `note` and `detune` on a pitch target
  only. The target, prescaler, count, parts, note and detune are those
  kept after this row (1.7), and a start without a cut has the bounds of
  the whole source. M is 0 where every part that the target uses is the
  identity, and otherwise a list of these parts, zeros included. They are
  those of its registers in target order (3.1.1), or on a pitch target the
  level part and on `pitchBuzzer` then the shape part (3.10.4).
- `change` always has the two resets, and any other field only where the
  change sets it. Its mapping has the parts it sets, by register in
  numeric order and then `"level"` and `"shape"`, such as
  `{"8":6,"10":6,"level":1}`.

**7.5 The length.** The header is followed by the number of frames that is
asked of the recorder, from frame 0. A tune that plays once ends with
`{"result":-1}` at frame R (4.6), and its record ends there too. Without a
number, a tune of R rows has this many.

| Tune | Frames | Coverage |
|---|---|---|
| Repeats to RR | R + (R - RR) | One pass and one loop |
| Plays once | R + 1 | One pass and the end report |

Two records of one tune with the same number of frames are equal, line for
line.

<a id="square-example"></a>

**7.6 The example.** This is one pass of `doc/tunes/example.json` (json.md
10, csv.md 8), four rows at 50 Hz that repeat to row 0. Timer A plays
source 1, `square 13`, on `setR8`. Row 3 stops it, and so may set R8 to 12
(rule 1(a)).

    {"rate":50,"timers":["A"],"sources":[{"rows":[13,0],"repeat":0}],"transformations":[]}
    {"result":0,"w":{"0":163,"1":2,"2":238,"7":56},"e":{"A":{"start":{"target":"setR8","source":1,"prescaler":50,"count":60,"timerReset":true,"placeReset":true,"deferred":false,"mapping":0,"first":0,"last":1}}}}
    {"result":0,"w":{"0":142,"1":12,"7":48},"e":{"A":{"change":{"prescaler":50,"count":61,"timerReset":false,"placeReset":false}}}}
    {"result":0,"w":{"0":251,"1":4},"e":{}}
    {"result":0,"w":{"0":89,"1":2,"7":56,"8":12},"e":{"A":{"stop":{}}}}

The line of row 1 has the prescaler, because the change sets it, also to
the same value. In row 2 the timer continues without an operation, so its
`e` is empty. Frame 4 has the line of row 0 again. One pass and one loop
are eight frames (7.5).

---

## 8. What a later version defines

This version leaves the following choices open.

**8.1** What a reader does after it has reported a version outside 3 to 17
(json.md 8.1, csv.md 5.1).

**8.2** Targets 35 to 127, including MC68901 writes, other groups
of YM2149 registers and reads wider than one byte (3.1.2).

**8.3** Sources with more than three values per row (3.2.1).

**8.4** The writes to the MC68901: the order of count and prescaler within
a step of 4.3, and the writes for a claim and a restore (3.3.6, 4.1, 4.7).

**8.5** Whether a tick can come between two steps of an operation, or
between an operation and the register writes of the frame (4.3).

**8.6** What the host does with a timer that still runs after a tune that
plays once (4.6), and what a player does between two tunes of a multi
(1.2).

**8.7** Where the player finds bits 7 and 6 for a write of R7 (2.4).
