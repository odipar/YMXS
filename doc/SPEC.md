# The YMXS format

YMXS defines tune data and playback on the Atari ST's YM2149 and MC68901.

| Task | Sections |
|---|---|
| Build a tune | [Structure](#1-the-tune-data-structure), [registers](#2-the-registers), [effects](#3-the-effects) |
| Play a tune | [Frame](#4-what-a-frame-does), [tick](#5-what-a-tick-does) |
| Check a tune | [Writer rules](#6-the-rules-a-writer-satisfies) |
| Compare implementations | [Recorder output](#7-what-a-recorder-reports) |
| Choose host behaviour | [Open choices](#8-what-a-later-version-defines) |

[JSON](json.md) and [CSV](csv.md) encode the same structure. A
player can define a binary layout. Read the file version first
and reject versions outside the **Read** range (json.md 2.4).
Emit the **Write** version in both JSON and CSV.

| Structure | Write | Read |
|---|---|---|
| YMXS | 15 | 3 to 15 |

**Conventions.** Cite clauses by number (4.3 or 3.2.1), section 6 rules as
rule 1 and conditions as rule 1(a). `Note:` marks informative text. Ranges
include both ends. Integer division discards the remainder.

| Placeholder in a report | Meaning |
|---|---|
| `Rn` | Register |
| `setRn`, `setRm` | Target names from 3.1.2, including `setToneA` |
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

The host owns bits 7 and 6 of R7, timers outside the tune and each
explicit timer while the host has it (1.10, 4.7).

**Terms.** A *frame* is one player call (4.2), a *tick* one timer
interrupt (5.1) and a *row* one table entry (1.6). Measure tune rates
in frames per second (1.3) and effect rates in ticks per second (3.3.1).

| Term | Definition |
|---|---|
| *Pass* | Frames from row 0 through the last row (4.5) |
| *Loop* | Frames from the repeat row through the last row (4.5) |
| *Error of the structure* | A condition in 1.11 |
| *Error of the form* | A condition in json.md 8.1 or csv.md 5.1 |
| *Warning* | A breach of rule 1, 2, 3 or 4 (6.5) |

See 1.10 and 4.7 for timer ownership, 3.8 for *copy from frame* and
*frame value*, 3.9 for *sync*, *step* and *sync length*, 6.2 for
*running*, *idle* and *run out*, and 6.3 for a *run*.

---

## 1. The tune data structure

**1.1** These Java declarations define the structure and its names.
Every declaration is normative.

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

    record Tune(String title, String composer, String writer, int rate,
                List<Source> sources, List<Transformation> transformations,
                Table<Row> table, String author, String comments) {

        public Tune(String title, String composer, String writer, int rate,
                    List<Source> sources, List<Transformation> transformations,
                    Table<Row> table) {
            this(title, composer, writer, rate, sources, transformations, table, "", "");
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
                  boolean timerReset, boolean placeReset)
            implements Operation { }

    record Stop() implements Operation { }

    record Cut(int first, int last) { }

    sealed interface Target permits SetRegister, SetTone, SetNoise,
            SetEnvelope, SetVoice, SetBuzzer { }

    record SetRegister(Register register) implements Target { }

    record SetTone(Voice voice, boolean sync) implements Target { }

    record SetNoise(Voice voice) implements Target { }

    record SetEnvelope() implements Target { }

    record SetVoice(Voice voice, boolean sync) implements Target { }

    record SetBuzzer() implements Target { }

    record Source(String name, Table<List<Integer>> table) { }

    record Transformation(String name, List<Integer> entries) { }

    enum Register {
        R0, R1, R2, R3, R4, R5, R6, R7, R8, R9, R10, R11, R12, R13
    }

    enum Voice { A, B, C }

    enum Timer { A, B, C, D }

    enum Prescaler { BY_4, BY_10, BY_16, BY_50, BY_64, BY_100, BY_200 }
}
```

**1.2 A multi.** The host selects a tune by number from 1. Require
at least one tune. Any structure error blocks the whole multi (1.11).

**1.3 A tune.** Supply display text (title, composer, writer), rate
(1 to 2,147,483,647 host calls per second), sources, transformations
(1.9) and a row table. Supply the author and the comments where the
tune has them, and empty text otherwise. The author made the tune and
the composer wrote its music. The comments are lines of text about the
tune, separated by line feeds (U+000A).

**1.4 A table.** Number R ≥ 1 rows from 0. Read one tune row per
frame (4) and one source row per tick (5). A tune has at most
1,048,576 rows, 5.8 hours at 50 Hz.

**1.5 Row order.** Advance by one. After R - 1 return to the repeat
row (0 to R - 1) if present, otherwise end the table.

**1.6 A row.** Allow at most one write per register and one operation
per timer. Preserve omitted registers. Timers without operations
continue unless restored (4.7).

| Field | Frame step (4.2) | Action |
|---|---|---|
| `claims` | 3 | Claim listed timers (4.7). |
| `operations` | 3 | Apply listed operations (4.3). |
| `syncs` | 4 | Sync listed voices (3.9). |
| `registers` | 4 | Write listed registers (4.4). |
| `restores` | 5 | Return listed timers to the host (4.7). |

`syncSteps` sets lengths (1 to 16, initially 1) per voice. Omission
and wrap preserve them. Frame syncs and starts use the length after
the current row's update (3.9.1, 3.9.3, 3.9.5). The first tick may
use the previous length (3.9.4).

**1.7 Effects.** Each of the four timers runs at most one effect.
An effect connects a source to a target through a mapping and cut.
Prescaler and count set its rate (3.3).

| `Operation` (1.1) | Action (4.3) |
|---|---|
| `Start` | Connect `source` at this frame. If `deferred` and running, switch at the last tick of the current cut (3.5). |
| `Change` | Update specified fields of the running effect. |
| `Stop` | Stop the timer. |

A `Start` has an optional `target`, a `deferred` flag and a `change`.
Both `change` and `Change` specify optional `prescaler`, `count`
and `cut`, `mapping` parts and two reset flags (3.4).

Keep these values per timer, separate from the running effect.

| Field | Initial value |
|---|---|
| Target, prescaler, count | Unset |
| Mapping part per register | Identity (0) |

At each frame replace supplied values, even on idle timers or deferred
starts. Omission, `Stop` and wrap preserve them. Values *after row N*
include that row's updates. Each start uses those values and its
specified cut, defaulting to the whole source (3.7.1).

**1.8 Targets, sources and mappings.** Match source width to target
width (3.1, 3.2). At ticks read within the cut (3.7). Map value i
through the part for target register i (3.6).

| Width | Target |
|---|---|
| 1 | `SetRegister` |
| 2 | `SetTone`, `SetNoise`, `SetEnvelope` |
| 3 | `SetVoice`, `SetBuzzer` |

With `sync` set, `SetTone` and `SetVoice` sync the voice on period
writes (3.9).

**1.9 Sources and transformations.** Number each list from 1 in order,
including unused entries and duplicates even with identical names
and contents. `Start` selects a source, each mapping part a
transformation. Source 0 copies one row of frame values (3.8).
Part 0 selects identity.

**1.10 Timers.** List explicit and implicit timers in A to D order.

| Condition, first match | Timer | Initial owner |
|---|---|---|
| Any claim or restore | *Explicit* | Host |
| Any start | *Implicit* | Tune (4.1) |
| Changes or stops alone, or unused | Outside the tune | Host |

Process rows from 0. A claim transfers ownership to the tune
*at row N*. A restore returns it to the host *after row N*.
Otherwise ownership continues. At wrap require the same owner
after the last row as before the repeat row (1.11).

<a id="structure-errors"></a>

**1.11 Errors of the structure.** Reject a structure with any condition
below. Report all applicable lines in 1.12 order, skipping dependent
checks as specified there.

- H is frames per second, T ticks per second and C a timer count.
- R counts rows. N is a tune row, J a source row and X a repeat row.
  F and L are the first and last rows of a cut.
- S counts sources and G transformations. Q is a source number and P a
  transformation number. E counts entries and K is a key.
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
| Transformation length E outside 1 to 256 | `the transformation has E entries, and a transformation has 1 to 256` |
| Transformation entry K has V outside 0 to 255 | `entry K is V, and an entry is 0 to 255` |
| Register value V outside 0 to M | `Rn is 0 to M, and this row sets it to V` |
| `Start` missing kept prescaler (1.7) | `a start of no prescaler, and this timer keeps none` |
| `Start` missing kept count | `a start of no count, and this timer keeps none` |
| `Change` without prescaler, count, mapping, cut or either reset | `a change of no field and no reset: a change sets one at least` |
| `Start` source Q outside 0 to S (1.9) | `a start of source Q, and the tune has S` |
| `Start` missing kept target (1.7) | `a start of no target, and this timer keeps none` |
| `Start` or `Change` count C outside 0 to 255 | `a count of C: a timer's data register is a byte, 0 to 255, and 0 counts 256` |
| T > 125,000 on `Start` or `Change` supplying prescaler or count, kept count 0 to 255 (3.3.4) | `a rate of T ticks a second: a 68000 at 8 MHz enters an interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it has` |
| `Start` with empty source | `the source has no rows: a clock reads one` |
| `Start` source repeat X outside 0 to R - 1 | `the source has R rows and repeats to row X` |
| `Start` source row J has V < 0 | `row J is V, and a register is 0 upward` |
| `Start` source row J width W outside 1 to 3 | `row J has W values, and a row of a source has 1 to 3` |
| `Start` source widths differ (W at row 0, Y at first mismatch) | `the source has rows of W and of Y values, and a source has one width` |
| `Start` source width W ≠ kept target width U (3.2.1) | `a source of W values a row on setRn, which reads U` |
| `Start` identity part i, row J value V > M (3.6.3) | `a source on setRn whose row J is V, and the target is 0 to M` |
| `Start` part i, row J key V > K (3.6.5) | `a source on setRn whose row J is V, and a key is 0 to K` |
| `Start` or `Change` part i selects P outside 0 to G (1.9) | `a mapping through transformation P, and the tune has G` |
| `Start` part i, row J maps to V > M | `value i of row J maps to V on setRn, and the target is 0 to M` |
| Copy from frame on setRm (3.8.4). Row N sets Rn to V > last key K of part i | `row N sets Rn to V, which copy from frame on setRm reads, and a key is 0 to K` |
| Copy from frame on setRm. Row N sets Rn to K mapping through part i to V > M | `row N sets Rn to K, which maps to V on setRm, and the target is 0 to M` |
| `Start` on nonempty source, F outside 0 to R - 1 | `the source has R rows and the cut begins at row F` |
| `Start` on nonempty source, L outside 0 to R - 1 | `the source has R rows and the cut ends at row L` |
| `Start` on nonempty source, L < F | `a cut of rows F to L: a cut ends at or after the row it begins at` |
| Mapping `Change` part i, source row J key V > K | `a source on setRn whose row J is V, and a key is 0 to K` |
| Mapping `Change` part i, source row J maps to V > M | `value i of row J maps to V on setRn, and the target is 0 to M` |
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

Track kept values and timer ownership from row 0 (1.7, 1.10).
Duplicate claims and restores leave ownership unchanged. For rate
checks use the prescaler and count kept after the row.

- Check each start with its source, cut (default whole source) and
  target and parts kept after its row.
- Check mapping and cut changes against every start on the timer,
  earlier or later. For mappings replace only the changed parts
  (3.6.5). For cuts check each source (3.7.1). A cut below row 0 is
  an error on any timer.
- For starts and mapping changes check copy from frame as one row
  with the values in 3.8.4.

**1.12 The order of the report.** Report an empty multi first. Visit
tunes in number order. Prefix each line with `tune N: ` only when
checking a multi. Prefixes accumulate.

| Report field | Line feed | Carriage return |
|---|---|---|
| NAME | `\n` | `\r` |

**Per tune**

1. Check rate, empty table, row count above 1,048,576, then repeat row.
2. Visit transformations in number order (1.9). Prefix lines with
   `transformation F, NAME: ` (number and escaped name). Check entry
   count, then entries outside 0 to 255 in key order.
3. Visit rows in order. Prefix lines with `row N: `. Use the tune
   number for N in the tune prefix and row number here.
4. For repeat rows in 0 to R - 1 check explicit timers A to D for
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
   missing kept target, prescaler and count in order.
2. Check supplied count.
3. Check rate on every `Start` and on `Change` supplying prescaler
   or count. Skip unless both are kept and count is in 0 to 255.
4. For `Start` with source 0 to S and kept target, check source below.
5. Check parts outside 0 to G in R0 to R13 order. Skip value checks
   through invalid parts.
6. For a mapping `Change` visit each distinct combination of source,
   target and parts started on this timer with matching width.
   In source row order check keys above the last key and mapped
   values above the register maximum.
7. For a cut `Change` check F below 0, then L below F. For each
   distinct nonempty source started on this timer check F then L
   against 0 to R - 1.

In steps 6 and 7 consider only starts with source 0 to S and a kept
target. Visit combinations or sources in first start order. Prefix
their errors with `start of row Z: ` using that first start's row Z.

**Source checks for step 4**

1. Check for an empty table, then check the repeat row.
2. Check widths outside 1 to 3, inconsistent widths, then width
   mismatch with the target.
3. Check negative values in row order.
4. If all width checks pass, check identity values above the register
   maximum or keys above the last key, then mapped values above the
   register maximum, in row order.
5. For a nonempty source, check F, then L, against 0 to R - 1, then
   check L below F.

Use the rows and order of 3.8.4 for copy from frame. Within each check,
visit values in each source row from index 0. Skip negative values
after reporting them. For a transformation with 1 to 256 entries,
report keys above the last key and look up only valid keys. Compare
only entries in 0 to 255 with the register maximum. Skip lookups and
key checks for other transformation lengths.

---

## 2. The registers

**2.1** A row may set R0 to R13. Values outside 0 to the listed
maximum are structure errors (1.11). The host controls the YM2149
I/O ports R14 and R15.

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

**2.2 Periods.** A row can set either register of a twelve-bit tone
period or the sixteen-bit envelope period independently (1.6).

**2.3 Volume.** In R8 to R10, use bits 3 to 0 as the level unless
bit 4 is set (16 to 31). Then use the envelope level.

**2.4 Mixing.** A set bit in R7 silences the indicated input.

| Bit | Input |
|---|---|
| 0 | Tone A |
| 1 | Tone B |
| 2 | Tone C |
| 3 | Noise A |
| 4 | Noise B |
| 5 | Noise C |

Every frame (4.4) or tick (3.1.1) write to the eight-bit R7 sets
bits 5 to 0 and preserves the host's I/O direction bits 7 and 6.

**2.5 Envelope shape.** Write R13 whenever set unless copy from
frame leaves it to ticks (3.8.3). Every `setR13` tick writes the
mapped value (3.1.1, 3.6.4). Each write restarts the envelope even
at unchanged shape.

---

## 3. The effects

### 3.1 The targets

**3.1.1** Each tick writes one source row. Map value i through the
part for register i in target order (3.6). Width must match (3.2.1).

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

On `setR7` preserve bits 7 and 6. The last R6 write sets noise for
all three voices. Volume bit 4 selects the envelope (2.3). Choose
write order subject to these constraints.

- Write a 12-bit tone period fine first, briefly combining new fine
  with old coarse (2.2).
- For a buzzer write the 16-bit envelope period before shape (2.5).
- For *sync targets* (`SetTone` or `SetVoice` with `sync` set), use
  the five period writes in 3.9.1. Write `SetVoice` volume last.

**3.1.2** Target numbers follow table order, A through C within a
group. `setRn` uses register number n. Reserve 31 to 127 (8.2).

### 3.2 The sources

**3.2.1** A source has a display and report name and a playback
table (1.4). All rows have the same width, 1 to 3 values, matching
every target that reads the source (1.11).

**3.2.2** Validate every row at each start and for every mapping
change on that timer (3.6.5). Check key and register ranges (1.11).

**3.2.3** Timers sharing a source number (1.9) have independent places
and cuts.

### 3.3 The rate

**3.3.1** A timer ticks at zero on the divided clock. For count C,
ticks per second = `2,457,600 / (divisor × counted(C))`.

**3.3.2** MC68901 control code 0 stops the timer. Codes 1 to 7 select
the prescaler.

| prescaler | divides by | control code |
|---|---|---|
| `BY_4` | 4 | 1 |
| `BY_10` | 10 | 2 |
| `BY_16` | 16 | 3 |
| `BY_50` | 50 | 4 |
| `BY_64` | 64 | 5 |
| `BY_100` | 100 | 6 |
| `BY_200` | 200 | 7 |

**3.3.3** Timer data byte C ranges from 0 to 255 (1.11). Count
`counted(C)` divided clock steps per period, C for 1 to 255 or
256 for 0.

**3.3.4** Rates above 125,000 ticks per second are errors (1.11).
The minimum is 48 (C = 0, divisor 200). C = 1 at divisor 4 yields
614,400 and fails.

Note: an 8 MHz 68000 spends 44 cycles entering and 20 leaving each
interrupt. 8,000,000 / 64 = 125,000.

**3.3.5 Running timer.** A new count loads at zero for the next
period. A new prescaler applies immediately to remaining steps
unless `timerReset` restarts the period (3.4.1).

**3.3.6** MC68901 writes, including count and prescaler order,
claims and restores, are implementation choices (4.3, 8.4).

### 3.4 The two resets

**3.4.1 `timerReset`.** If set, stop before writing count and
prescaler (4.3). A stopped timer starts a full period at the write
regardless of the flag. Otherwise continue the current period (3.3.5).

**3.4.2 The place.** Each timer's place selects the next source row,
initially 0 (4.1). Only ticks (5.2) and step 4 of `Start` or `Change`
(4.3) move it. `Stop` preserves it.

**3.4.3 `placeReset`.** If set, use the cut's first row (0 for the
whole table). Otherwise use place modulo new source length, or the
first row of the cut if the result lies outside it.

With the flag clear, equal lengths preserve a place inside the cut,
including a `Change` with unchanged bounds. Across such a `Start`
two ticks of a two-row source remain one period apart if the rate
and timer phase stay unchanged. For a new four-row source without
a cut, place 5 becomes 1.

### 3.5 A deferred start

**3.5.1** On a running timer save a deferred `Start` as *pending*
with the values kept after its row (1.7).

**3.5.2** Play from place P through the current cut's last row L.
On that tick perform the saved start before any repeat (5.2 step 4).

**3.5.3** Apply the saved resets (3.4). With `placeReset` clear use
(L + 1) modulo the new source length, or the new cut's first row if
outside it.

For whole tables L + 1 equals the old length R. These are the first
rows for new length R' and place P at the frame.

| R | R' | at its frame, `placeReset` clear | deferred, `placeReset` clear | either, `placeReset` set |
|---|---|---|---|---|
| 2 | 2 | P | 0 | 0 |
| 4 | 4 | P | 0 | 0 |
| 16 | 4 | P modulo 4 | 0 | 0 |
| 4 | 3 | P modulo 3 | 1 | 0 |
| 2 | 4 | P | 2 | 0 |
| 4 | 16 | P | 4 | 0 |

**3.5.4** On a stopped timer start immediately, even if deferred.

**3.5.5** Each timer has one pending slot.

| Event | Pending start |
|---|---|
| `Stop` or immediate `Start` | Discard |
| Another deferred start while running | Replace |
| `Change` | Preserve. Update kept values and running effect (1.7, 4.3). A cut change moves the switch to the new last tick. |
| Wrap (4.5) or end (4.6) | Preserve |

### 3.6 Transformations and mappings

**3.6.1 Lookup tables.** A *transformation* has a name for display,
reports and equality. Require E = 1 to 256 entries of 0 to 255
(1.11). A *key* k selects `entries[k]`. Keys range from 0 to E - 1,
the *last key*.

**3.6.2 Parts.** Part 0 selects *identity*. Part n selects
transformation n (1.9). Its key range applies even if every
entry k equals k.

**3.6.3 Mapping a source row.** A *mapping* sets one *part* per
listed register. Each starts at 0. `Start` installs the parts kept
after its row (1.7). A mapping change affects subsequent ticks
without changing source, target, rate, cut or place (4.3).

Example. A pending start saved part n for R8. Change R8 to part 0.
Ticks use identity until the switch, then n. A later start omitting
R8 inherits 0.

**3.6.4 At a tick.** For source value k use the corresponding target
register's part. Write k for identity or `entries[k]` for lookup.
Ignore other parts. Preserve source and transformation data.
Frame writes bypass lookup.

Follow target write order (3.1.1). Preserve R7 bits 7 and 6.
Each R13 write restarts the envelope (2.4, 2.5).

**3.6.5 Checking mappings.** Check all source rows, even outside
the cut. At each start use its source and the target and parts
kept after that row. Check each changed part against every start
on the same timer, including later starts (1.11, 1.12).

Require part 0 through the transformation count. Identity values
must fit the register. Lookup keys may exceed the register maximum
if they index an entry that fits the register.

For fixed volume `V15` preserves level and `V0` writes silence.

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

- Share a sample across `setR8`, `setR9` and `setR10`. Separate
  tables scale levels or convert byte keys to fixed volume.
- Fade by changing tables each frame with the envelope bit clear
  (2.3). The next tick uses the new levels at the same rate and place.
- On `setVoiceA` apply `Vn` to R8 alone as on `setR8`. Identity on
  R0 and R1 preserves pitch changes.

### 3.7 Cuts

**3.7.1 A cut.** For R source rows require 0 ≤ F ≤ L < R (1.11).
`Start` defaults to the *whole table*, 0 to R - 1 (1.7). `Change`
can replace the running cut independently per timer (3.2.3, 4.3).

**3.7.2 Next row.** Advance by one through L. At L apply a pending
start first (3.5.2). Otherwise stop for play once, or loop to the
repeat row if within F to L, else F (1.5).

**3.7.3 Place.** On `Start` or `Change` use F if `placeReset` is set.
Otherwise `Start` uses the modulo rule (3.4.3) and `Change` preserves
the place if in range, else uses F.

**3.7.4 Uses (informative).**

- A 256-row wave repeating to 0 loops over 32 rows with cut 64 to
  95. Move or narrow the cut each frame at the same rate and mapping.
- For play once change L to end the sample there.
- To shorten a loop but retain its attack keep the repeat row in range.

In [cut.json](tunes/cut.json), `setR8` reads a 32-row triangle. From
0 to 15 on row 0 the cut moves two rows per frame to 16 to 31,
then narrows to 16 to 23 and 20 to 23.

### 3.8 Copy from frame

**3.8.1 Frame values.** Initialise each to 0 (rule 4). Update only
registers set at frame step 4 (4.4). Preserve values at wrap.

**3.8.2 Source 0.** Repeat one row at 0 in every tune (1.9).
Place is 0, cut 0 to 0. A pending start runs on the next tick
(3.5.2). Match any target width. Read frame values in target order,
e.g. R8 for `setR8` or R0, R1, R8 for `setVoiceA`. Apply the current
mapping, including changes (3.6.4).

**3.8.3 Frame writes.** While copy runs at step 4 update frame
values only (rule 1(e)). Ticks write mapped values. This applies
even after a start sync on the same row (3.9.5). Write normally
on stop (6.2 d).

**3.8.4 Checks.** Use R = 1 (1.11, 1.12). Visit tune rows in order,
then target registers in target order. Report invalid values on
their tune row. In-range values fit identity. For lookup report
keys above the last key or entries above the register maximum.

**3.8.5 Uses (informative).** For a sync buzzer use `setR13`.
Each tick restarts the envelope with the tune's shape (2.5).
A fixed one-row source needs another `Start` to change shape.
With `setBuzzer` the period follows the tune too. See
[copy-from-frame.json](conformance/tunes/copy-from-frame.json)
for both and mapped `setVoiceB`.

<a id="square-sync"></a>

### 3.9 A sync

**3.9.1 The writes.** A *sync* restarts a voice's square wave.
Use the voice's tone period from the frame for a frame sync (3.9.3)
and the mapped source period at a tick or start (3.9.4, 3.9.5).

One tone generator *step* lasts 8 chip clock cycles or 32 cycles
of an 8 MHz 68000 on an ST. For *sync length* n (1 to 16, 1.6)
perform all five writes on time, even for old or new values of 0.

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
CPU cycles span 7.98 chip cycles. For about 0.27n% of initial phases, the
64n CPU cycles between writes 1 and 3 span only 2n - 1 steps, all after
write 2. The wave then flips n times if the count at write 1 was at least
1, or n - 1 times if it was 0. The earlier YMXS 0.13.1 sync used n steps
at period 0 and missed a step in about n * 0.13% of syncs at every count.

**3.9.3 At a frame.** Before 4.4 step 1 process `syncs` in A to C
order. Defer ticks until the group finishes.

- If any effect runs on either period register at step 4 (6.2 d),
  including copy from frame, skip the frame sync (rule 1(f)).
  Only a sync target can sync that voice here (3.9.4, 3.9.5).
- Otherwise use the updated length (1.6). For each period register
  use the row's value if set, else the previous frame value (3.8.1).
  Step 1 leaves the result in place.

**3.9.4 At a tick.** At 5.2 step 2 sync to the mapped source period
(3.1.1). Defer other ticks until the writes finish. `syncToneV`
reads two values and `syncVoiceV` three, even for copy (3.8.2).

| Tick after frame step 4 | Sync length (1.6) |
|---|---|
| First, if the frame started the effect (6.2 e) | Current row |
| First, if an operation synced the voice at a start (3.9.5) | Current row |
| First, if a start was pending at step 4 (3.5) | Current row |
| First in all other cases | Previous row |
| Later ticks before the next frame | Current row |

Note: with copy from frame the first tick writes the new period.
The preceding interval uses the old period unless a start sync
already set the new one (3.8.3).

Note: for hard sync use copy from frame on `syncToneA`. The timer
sets restart times and tune rows set pitch. To restore the previous
level at each restart choose lengths across rows as follows.

1. Count flips from the end of one sync's steps at period 2 to
   the end of the next's. Start the counter at 1. Count each flip
   when it reaches the tune period between syncs. Add n flips for
   the next sync of length n. An even total restores the level.
2. Normally a row's length applies from the second tick through
   the first tick after the next frame. Check the preceding sync
   length too. The second tick follows a sync at the previous
   row's length. If the timer starts a full period on this row,
   the first tick follows a start sync at the current length (3.9.5).
3. For fractional tick intervals test both floor and ceiling in whole
   steps. Allow the widest margin possible up to 5 steps either way.
   The 68000 finishes its current instruction before interrupt
   service. The longest instructions last about 5 steps.

**3.9.5 At a start.** At step 5 of `Start` or `Change` (4.3) sync at
the length after the latest frame row (1.6). Use the next tick's
period. Map the source at the current place without advancing
(3.1.1, 3.6.4). For copy at a frame combine supplied and retained
values as in 3.9.3.

Time the sync like a tick at period start. Defer ticks during the
writes. The first tick follows one period later.

Note: without this sync the old period persists until the first tick.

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

---

## 4. What a frame does

**4.1 Before the first frame** perform these steps in order.

1. Claim implicit timers only (1.10). The host retains explicit
   timers until claimed (4.7).
2. Stop each claimed timer. Clear pending starts (3.5).
3. Set every tune timer's place to 0 (3.4.2).
4. Select row 0. Preserve chip registers until set.

Note: the host can use the operating system's 200 Hz clock while
it owns Timer C.

**4.2 A frame** is one host call. Complete each step in order.
Process each timer group in A, B, C, D order.

1. If ended (4.6), report -1 and return.
2. Read the current row.
3. Apply all claims (4.7), then all timer operations (4.3).
4. Perform frame syncs and register writes (4.4).
5. Apply all restores (4.7). At the last row of a play-once tune
   mark the tune ended (4.6). Otherwise select the next row (1.5).
6. Report 0.

**4.3 The three operations.** Leave timers outside the tune and
their registers unchanged (1.10). A `Stop` on such a timer breaks
rule 3 except at the repeat row (3(a)). For tune timers update kept
values at the frame on `Start` or `Change` (1.7).

**Stop.** Stop the timer, disconnect the source and discard any
pending start. Preserve place (3.4.3). Remain idle until `Start`.

**Deferred start while running.** Replace the pending start with
the source, cut, resets and values kept after this row. Continue
playback until the switch (5.2 step 4). Then execute the saved
start once, without updating kept values again.

**Start at a frame or switch.** Clear the pending slot. Use target,
prescaler, count and parts kept after the original start row (1.7).

1. If `timerReset` is set, stop the timer.
2. Connect source, target, mapping and cut (3.6, 3.7). Ticks use
   them from this step (5).
3. Write prescaler and count. Start a full period if stopped,
   otherwise continue the current period (3.3.5).
4. With `placeReset` set use the cut's first row. Otherwise use place
   modulo new source length, or the first row if outside (3.4.3).
5. If step 3 started a full period on a sync target, sync the voice
   (3.1.1, 3.9.5).

**Change.** Preserve any pending start (3.5.5). On an idle timer
update only kept values. On a running timer proceed in order.

1. Apply step 1 of `Start`.
2. Replace only supplied mapping parts and cut.
3. If prescaler, count or `timerReset` is set, apply step 3 of
   `Start` with current values for omitted fields.
4. Apply steps 4 and 5 of `Start` in order.

Tick timing between steps and before 4.4 is open (8.5).

**4.4 The registers.** Perform frame syncs first (3.9.3). Then process
set registers in these groups, in any order within a group.

1. R0 to R5, skipping periods already written by a frame sync.
2. R6, R11 and R12.
3. R8, R9 and R10.
4. R7, preserving bits 7 and 6 (2.4).
5. R13, restarting the envelope even for a repeated value (2.5).

Update the frame value of every set register (3.8.1). Skip the chip
write for registers under copy from frame (3.8.3). Other running
effects do not suppress writes (rule 1). Leave unset registers alone
except during sync.

**4.5 The wrap.** For R rows repeating to RR read R rows on the
first pass, then R - RR per loop (1.5). Preserve all timer settings,
place, mapping, cut, pending starts and kept values. Process claims
and restores on every pass (4.7). Apply rules 1(d) and 3(a) at RR.

**4.6 The end.** For play once report 0 on frames 0 to R - 1.
From frame R report -1. Leave row, registers, timers, effects,
pending starts and kept values unchanged (1.7). The host controls
running timers after playback (8.6).

**4.7 Claims and restores.** Preserve place and kept values (1.7).
MC68901 writes are implementation choices (8.4).

- **Claim (step 3).** Acquire an idle timer without a pending
  `Start`. Its interrupts become tune ticks (5).
- **Restore (step 5).** Stop the timer, discard any pending `Start`
  and return it to the host. An effect running at restore was active
  at step 4 (6.2).

Note: save host settings at claim and restore them on return to
resume interrupts at the host rate on the host handler.

---

## 5. What a tick does

**5.1** A *tick* is an interrupt from a timer the tune owns (4.7).
It occurs once per period (3.3.1).

**5.2** At each tick of a running effect proceed in order.

1. Read the source row at the place.
2. Apply the mapping and write the target registers (3.6.4, 3.1.1).
3. Advance to the next row under the cut and return if one exists.
   At L a pending `Start` prevents a repeat (3.7.2).
4. At L with a pending start, set the place to L + 1 and perform the
   saved start (4.3). Otherwise stop the timer at place L. The last
   register value persists until rewritten. A later start with
   `placeReset` clear uses L modulo the new length, adjusted for its
   cut (3.4.3).

**5.3** Only frames read tune rows. During normal continuation,
preserve timer registers and count the next period using the current
count setting (3.3.5).

**5.4** Only `Start` connects a source and starts an idle timer.
`Change` leaves an idle timer idle (4.3).

---

## 6. The rules a writer satisfies

**6.1** After the structure passes 1.11 check the four rules.
Warnings (6.3, 6.5) leave frame and tick behaviour unchanged.

**6.2 Effect lifetime.**

- (a) Begin at `Start` step 2 (4.3). End at the first `Stop`,
  replacement at that step, restore (4.7) or final nonrepeating
  tick (5.2 step 4). A pending `Start` prevents repeat (3.5.2).
  `Change` preserves the effect.
- (b) The effect runs on every target register through its mapping
  (3.1.1, 3.6.4).
- (c) The timer is idle between effects.
- (d) At frame step 4 (4.2) immediate starts are active and stopped
  effects have ended. Restores follow at step 5. Pending starts
  begin at tick step 4 (5.2).
- (e) Use the `Start` and `Stop` rows as start and stop rows. For a
  pending start use the first row read after the switch tick.

**Rule 1. Leave registers in use by an effect unchanged.**

- 1(a) Test at frame step 4. A write on the start row breaks the
  rule. A write on the stop row sets the value after the effect (6.2 d).
- 1(b) If another effect starts on that register on the stop row,
  leave it unchanged.
- 1(c) R13 is exempt. Frame and tick writes restart the envelope.
- 1(d) Apply 1(a) across wrap (4.5). For effects still running,
  use `Stop` (3(a)), `Start` or `Change` with prescaler, count or
  `timerReset` on the repeat row. Other changes trigger the same
  warning as omission (6.3).
- 1(e) Copy from frame is exempt. The row supplies the value (3.8).
- 1(f) Skip frame sync if any effect runs on either period register
  at step 4, including copy from frame (3.9.3).

**Rule 2. The writer controls two timers sharing a register.**

- 2(a) Write ticks in arrival order at each timer's rate.
- 2(b) The writer controls values and order. Report the second
  start row (6.5).

**Rule 3. Allow one `Stop` after each `Start`.**

- 3(a) At repeat allow `Stop` on any timer, even before first start.
- 3(b) Allow `Stop` after a source runs out (5.2 step 4).
- 3(c) A restore counts as a stop (4.7). Another `Stop` before the
  next `Start` breaks the rule.

Note: stopping every effect at repeat applies that row's settings
after each wrap.

**Rule 4. Set each target register by the start of copy from frame.**

- 4(a) The start row counts. Until first set, ticks map the initial
  frame value 0 (3.8.1, 3.6.4).

**6.3 The check.** Scan rows once from 0. Visit timers A to D in
each pass and emit warnings in encounter order. Per timer track
kept values (1.7) separately from the effect and pending start.
Initially both slots are empty. Resolve starts at their original
row even if installed later.

An effect records target, source, start row S and first idle row U
(6.4). A repeating source has unbounded U until deferral. At row N
the effect runs if N < U. It is *reckoned* if U is bounded or step 1
set S. A *run* spans S through removal or the last row. At close
report rule 1 for writes counted in step 3 (6.5).

For each row N perform these steps.

1. If the effect has run out and a start is pending, clear the slot
   and perform that start from the rule 2 checks below with S = N.
2. Process operations in timer order.
   - (a) `Start`. For copy report rule 4 for each target register
     unset through N, in target order (3.1.1). If deferred while
     running, replace the pending start, bound U (6.4) and finish
     this operation. Otherwise clear the slot. Report rule 2 once
     per other running timer sharing any target register. Close
     and remove the old run. Install with S = N and U from 6.4.
   - (b) `Stop`. Clear the slot. Close and remove any effect, even
     if idle. If absent report rule 3 except at the repeat row.
   - (c) `Change`. Update kept values only. Preserve the model,
     run and pending start.
3. For each running effect except copy, count N once if the row
   sets any target register from R0 to R12. For each voice in
   `syncs` from A to C report rule 1(f) for each timer running on
   either period register, including copy. Finally for each restored
   timer clear the pending slot and close and remove its effect (4.7).

After the last row, finish as follows.

4. Close remaining runs. Retain effects and pending starts.
5. For repeating tunes check effects running at the last row except
   copy. Report rule 1(d) if the repeat row omits the operation or
   uses `Change` without prescaler or count and with `timerReset` clear.

**6.4 The reckoning.** Estimate the first idle row U of a play-once
effect from its `Start` at row S. Use the cut width W = last - first + 1,
the divisor D and count C kept after that row (1.7), and tune rate H.
Compute exactly with integer division.

    F = (W × D × counted(C) × H + 153,600 + 2,457,599) / 2,457,600
    U = S + F

A `Change` leaves U unchanged. Four rows at divisor 4, count 100 and
50 Hz yield F = 1. For a deferred `Start` at N on a running effect,
use U = min(U, N + F), even if U was unbounded (3.5.2). Use F from the
running effect's original `Start`. At most W rows remain from N.

Warnings that depend on the estimate (6.5) end with
`, which rests on how long a source that plays once runs, reckoned from
its rate`.

Note: 153,600 is a sixteenth of 2,457,600 for a start within a frame.
Adding 2,457,599 rounds a partial frame up.

**6.5 What a check reports.** Emit one line per warning. X and Y
are timers, V a voice, N the operation row, S the start row and T
the repeat row. K counts conflicting rows in one run, first F
and last L. For rules 1 and 1(d) use the first register in X's
target for Rn, even if only a later register conflicts. For rule 2
use the first register in X's target shared with Y (3.1.1).

Append the suffix in 6.4 for rule 1 if X's effect is reckoned.
For rule 2 append it if Y's effect is reckoned or step 1 of 6.3
performed the start.

| rule | condition | reported as |
|---|---|---|
| 1 | K = 1 | `row F: Timer X runs on Rn, and this row sets it` |
| 1 | K > 1 | `rows F to L: Timer X runs on Rn from row S, and K of them set it` |
| 1(f) | Sync on V at frame step 4. Use the first period register Rn in X's target. | `row N: Timer X runs on Rn, and this row syncs voice V: the frame leaves the sync to the effect` |
| 1(d) | X still running at wrap without the required operation at T (6.3 step 5) | `the tune repeats to row T, and Timer X runs on Rn when its last row has played: the wrap resumes with the timer running from the pass before` |
| 2 | X starts on Rn while Y runs on it | `row N: Timer X starts on Rn, where Timer Y runs: rule 2 leaves the order of two timers writing one register to the writer` |
| 3 | `Stop` with effect absent from model outside the repeat row | `row N: Timer X stops an effect this timer has not started` |
| 4 | Copy starts on setRm with Rn unset through N | `row N: Timer X starts copy from frame on setRm before a row sets Rn: its frame value is 0` |

Rules 1 and 2 test N < U (6.3). Rule 3 tests presence, so `Stop`
after U is valid (3(b)). Report runs at close even after warnings
for later rows. Count replacement rows toward the new run (1(a)).

Report tunes in number order. Prefix warnings with `tune N: ` only
for multiple tunes. Errors retain the prefix for a one-tune multi
(1.12).

**6.6 The example.** `doc/tunes/warnings.json` has eight rows at
50 Hz repeating to row 1. Both starts use `setR8`, divisor 200,
both resets and sources repeating to row 0.

| Row | Action |
|---|---|
| 0 | Set R7 to 56. Start Timer A, source 1 `square 15` (15, 0), count 100. |
| 1 to 4 | Set R8 to 12. |
| 2 | Start Timer B, source 2 `square 12` (12, 0), count 120. |
| 6 | Stop Timer C. |

The check reports these lines in order.

    row 2: Timer B starts on R8, where Timer A runs: rule 2 leaves the order of two timers writing one register to the writer
    row 6: Timer C stops an effect this timer has not started
    rows 1 to 4: Timer A runs on R8 from row 0, and 4 of them set it
    rows 2 to 4: Timer B runs on R8 from row 2, and 3 of them set it
    the tune repeats to row 1, and Timer A runs on R8 when its last row has played: the wrap resumes with the timer running from the pass before
    the tune repeats to row 1, and Timer B runs on R8 when its last row has played: the wrap resumes with the timer running from the pass before

Runs close after the last row, A before B, so rule 1 follows
rules 2 and 3. B includes its start row 2. Row 1 omits both timers,
hence both rule 1(d) warnings.

---

## 7. What a recorder reports

**7.1** Record section 4 for the selected tune (1.2). Include row
registers and operations. Omit ticks, tick writes and start sync
writes (3.9.5).

**7.2 The record.** Write one JSON object per line, header (7.3)
then frames (7.4). Use the key order below, decimal integers and
JSON `true`, `false` and `null`. Allow spaces only in strings. End
each line with byte 10 (line feed).

**7.3 The first line.** Write
`{"rate":H,"timers":[...],"sources":[...],"transformations":[...]}`.
Use `[]` for empty lists.

| Field | Contents |
|---|---|
| `rate` | Tune rate H in frames per second |
| `timers` | Timers of the tune (1.10), in order `"A"` to `"D"` |
| `sources` | All sources in number order (1.9), each `{"rows":[...],"repeat":RR}` |
| `transformations` | All transformations in number order (1.9), each an array of entries in key order |

In `rows`, flatten each source in row order, preserving its one to
three values per row (3.2.1). Rows (200, 1) and (100, 2) produce
`"rows":[200,1,100,2]`. RR is the repeat row or `null` for play once.

**7.4 A frame's line.** Write `{"result":0,"w":{...},"e":{...}}` for
each row read. Insert nonempty optional fields between `w` and `e` in
table order. Use `{}` for empty `w` or `e`.

| Field | Contents |
|---|---|
| `"w":{...}` | Key by register number. Include each value set by the row, R7 limited to six bits (2.4, 4.4). |
| `"s":[...]` | Voices the row syncs, including syncs left to effects (3.9.3) |
| `"lengths":{...}` | Key by voice. Include each length above 1 after the row (1.6). |
| `"claims":[...]` | Timers claimed by the row |
| `"restores":[...]` | Timers restored by the row |
| `"e":{...}` | Key by timer. Include operations on timers outside the tune (4.3). |

Order voices `"A"` to `"C"` and timers `"A"` to `"D"`. Sort register
keys `"0"` to `"13"` numerically (`"2"` before `"10"`). Record writes during
effects (6.1) or copy from frame (3.8.3). Record deferred starts
on their original row. Tick timing cannot change the record (7.1).

Write one operation object per timer in `e`.

| operation | object |
|---|---|
| `Start` | `{"start":{"target":"setRn","source":S,"prescaler":P,"count":C,"timerReset":B,"placeReset":B,"deferred":B,"mapping":M,"first":F,"last":L}}` |
| `Change` | `{"change":{"prescaler":P,"count":C,"timerReset":B,"placeReset":B,"mapping":{...},"first":F,"last":L}}` |
| `Stop` | `{"stop":{}}` |

Use target names (3.1.2), source S (0 for copy, 1.9), prescaler
divisor P (3.3.2), count C (3.3.3) and inclusive bounds F, L (3.7).
Each B is `true` or `false` (3.4, 3.5). Part 0 selects identity and
n selects transformation n (3.6.3).

- `start` includes all fields. Use target, prescaler, count and
  parts kept after this row (1.7). Default to the whole source.
  Write M as 0 for all identity parts, otherwise as an array of
  all parts in target order, including zeros (3.1.1).
- `change` always includes both resets. Include other fields only
  when supplied. Key supplied mapping parts by register in numeric
  order, e.g. `{"8":6,"10":6}`.

**7.5 The length.** After the header write the requested frames
from frame 0. For play once stop after `{"result":-1}` at frame R
if reached (4.6). For R rows use these defaults.

| Tune | Frames | Coverage |
|---|---|---|
| Repeats to RR | R + (R - RR) | One pass and one loop |
| Plays once | R + 1 | One pass and the end report |

For the same tune and frame count, records must match line for line.

<a id="square-example"></a>

**7.6 The example.** One pass of `doc/tunes/example.json` (json.md 10,
csv.md 8) spans four rows at 50 Hz repeating to row 0. Timer A
plays source 1 `square 13` on `setR8`. The stop on row 3 permits
the R8 write of 12 (rule 1(a)).

    {"rate":50,"timers":["A"],"sources":[{"rows":[13,0],"repeat":0}],"transformations":[]}
    {"result":0,"w":{"0":163,"1":2,"2":238,"7":56},"e":{"A":{"start":{"target":"setR8","source":1,"prescaler":50,"count":60,"timerReset":true,"placeReset":true,"deferred":false,"mapping":0,"first":0,"last":1}}}}
    {"result":0,"w":{"0":142,"1":12,"7":49},"e":{"A":{"change":{"prescaler":50,"count":61,"timerReset":false,"placeReset":false}}}}
    {"result":0,"w":{"0":251,"1":4},"e":{}}
    {"result":0,"w":{"0":89,"1":2,"7":56,"8":12},"e":{"A":{"stop":{}}}}

Row 1 records the repeated prescaler because the change supplies it.
Row 2 omits Timer A because it continues without an operation.
Frame 4 repeats the line for row 0. One pass and one loop span eight
frames (7.5).

---

## 8. What a later version defines

This version leaves the following choices open.

**8.1** Reader behaviour after the required error for a version
outside 3 to 15 (json.md 8.1, csv.md 5.1).

**8.2** Targets 31 to 127, including MC68901 writes, other groups
of YM2149 registers and reads wider than one byte (3.1.2).

**8.3** Sources with more than three values per row (3.2.1).

**8.4** MC68901 writes for 4.3, including count and prescaler order
within a step, and writes on claim and restore (3.3.6, 4.1, 4.7).

**8.5** Ticks between operation steps or between an operation and
frame register writes (4.3).

**8.6** Host handling of running timers after single-pass playback
(4.6) and player actions between tunes in a multi (1.2).

**8.7** How the player obtains bits 7 and 6 for R7 writes (2.4).
