# The YMXS format

Version 14 defines tune data and playback on the Atari ST's YM2149
and MC68901.

| Task | Sections |
|---|---|
| Build a tune | [Structure](#1-the-tune-data-structure), [registers](#2-the-registers), [effects](#3-the-effects) |
| Play a tune | [Frame](#4-what-a-frame-does), [tick](#5-what-a-tick-does) |
| Check a tune | [Writer rules](#6-the-rules-a-writer-satisfies) |
| Compare implementations | [Recorder output](#7-what-a-recorder-reports) |
| Choose host behaviour | [Open choices](#8-what-a-later-version-defines) |

A form encodes the structure as [JSON](json.md), [CSV](csv.md) or a
binary layout defined by a player. Read the file version first.
A writer writes 14, and a reader reads 14 and the eleven versions
before it, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4 and 3 (json.md 2.4).
Any other version is an error of the form.

**Conventions.** A clause is cited by number, 4.3 or 3.2.1; a rule of
section 6 as rule 1, a condition of one as rule 1(a). `Note:` begins an
informative sentence. A range includes both ends. Integer division
discards the remainder. In a reported text, `Rn` is a register, `setRn`
and `setRm` are two targets by their names of 3.1.2, `setToneA` among
them, `NAME` is a text, a capital letter after `Timer` is a timer's
letter, one after `voice` a voice's letter, and each other capital letter,
and `i`, is a decimal figure, each defined beside the text.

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

For timer ownership see *explicit* and *implicit* timers (1.10), *claim*
and *restore* (4.7). See 3.8 for *copy from frame* and *frame value*,
3.9 for *sync*, *step* and *sync length*, 6.2 for *runs*, *idle* and
*run out*, and 6.3 for a *run*.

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
                Table<Row> table) { }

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

**1.2 A multi.** A nonempty list of tunes, numbered from 1 in list order.
The host selects a tune by number. An error of the structure (1.11) in
any tune excludes the multi from playback.

**1.3 A tune.** A tune has a title, composer and writer for display, a
frame rate, sources, transformations (1.9) and a row table. The host
calls the player 1 to 2,147,483,647 times per second at the specified
rate. A rate below 1 is an error (1.11).

**1.4 A table.** Number R rows from 0. Require R ≥ 1 and an optional
repeat row in 0 to R - 1 (1.11). Read one tune row per frame (4) and one
source row per tick (5).

**1.5 The row after a row.** After row n, read n + 1. After R - 1,
return to the repeat row if present. Otherwise playback of the table
ends.

**1.6 A row.** Apply at most one write per register and one operation
per timer. Omitted registers retain their values. Timers without an
operation continue unchanged unless restored (4.7).

| Field | Action |
|---|---|
| `claims` | Claim the listed timers from the host at step 3 (4.7). |
| `operations` | Apply the operation for each listed timer. |
| `registers` | Write the value for each listed register. |
| `syncs` | Sync the square of each listed voice at step 4 (3.9). |
| `syncSteps` | Set the length for each listed voice to 1 to 16 (3.9.1). |
| `restores` | Return the listed timers to the host at step 5 (4.7). |

Each voice starts with sync length 1. Its length *after row N* includes
any update on that row. Omission and wrap preserve the length. Use it
for the frame sync, the ticks in 3.9.4 and the start in 3.9.5.

**1.7 An effect and the three operations.** Each of the four timers
identifies at most one running effect. An effect connects a source to a
target through a mapping and cut at the rate set by the prescaler and
count (3.3, 3.6 to 3.8).

| `Operation` (1.1) | Action (4) |
|---|---|
| `Start` | Connect `source` (1.9) to the timer's target. Replace a running effect at the frame, or at the last tick of its cut if `deferred` (3.5). |
| `Change` | Update the specified fields of the running effect. |
| `Stop` | Stop the timer. |

A `Start` has an optional `target`, a `deferred` flag and a `change`.
Both `change` and `Change` specify optional `prescaler`, `count` and
`cut`, the parts of `mapping`, and `timerReset` and `placeReset` (3.4).

Initially each timer has an unset target, prescaler and count, and
identity (part 0) for every register (3.6.3). At the frame, keep each
supplied target, prescaler, count and mapping part, even for an idle
timer or deferred start. `Stop` and wrap preserve them.

Values *after row N* include that row's operation. A `Start` uses the
values kept after its row and its specified cut, defaulting to the whole
source (3.7.1).

**1.8 Targets, sources and mappings.** A named source table has one to
three values per row (3.2). Match its width to the target (1.11).

| Registers written | Target (3.1) |
|---|---|
| One | `SetRegister` |
| Two | `SetTone`, `SetNoise`, `SetEnvelope` |
| Three | `SetVoice`, `SetBuzzer` |

With `sync` set, `SetTone` and `SetVoice` sync the voice when writing
its period (3.9). Source 0 copies the frame values of the target
registers into one row (3.8). Each mapping part selects a transformation
for one register (3.6). Apply register i's part to value i. The cut
bounds the source rows read at ticks (3.7).

**1.9 The sources and the transformations of a tune.** Number each list
from 1, including unused and duplicate entries. Equal names and contents
do not merge entries. A `Start` selects a source and a mapping part
selects a transformation by number. Reserve 0 for copy from frame and
identity respectively.

**1.10 The timers of a tune.** List timers A to D in order. Include a
timer if any row starts, claims or restores it. A timer with only
changes and stops is outside the tune. A claim or restore makes a timer
*explicit*. All other included timers are *implicit*.

The host initially owns each explicit timer. Process rows from 0. A
claim transfers ownership to the tune *at row N*. A restore returns it
to the host *after row N*. Otherwise ownership continues. For a loop,
ownership after the last row must match ownership before the repeat row
(1.11).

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
| Tune rate H below 1 | `a rate of H: a player is called at least once a second` |
| Empty tune table | `the tune has no rows: a clock reads one` |
| Tune repeat row X outside 0 to R - 1 | `the tune has R rows and repeats to row X` |
| Transformation length E outside 1 to 256 | `the transformation has E entries, and a transformation has 1 to 256` |
| Transformation entry K outside 0 to 255 | `entry K is V, and an entry is 0 to 255` |
| Register value V outside 0 to M | `Rn is 0 to M, and this row sets it to V` |
| `Start` without a kept prescaler after the row (1.7) | `a start of no prescaler, and this timer keeps none` |
| `Start` without a kept count after the row | `a start of no count, and this timer keeps none` |
| `Change` without prescaler, count, mapping, cut or either reset | `a change of no field and no reset: a change sets one at least` |
| `Start` with source Q outside 0 to S (1.9) | `a start of source Q, and the tune has S` |
| `Start` without a kept target after the row (1.7) | `a start of no target, and this timer keeps none` |
| `Start` or `Change` with count C outside 0 to 255 | `a count of C: a timer's data register is a byte, 0 to 255, and 0 counts 256` |
| Rate T above 125,000 on a `Start` or a `Change` of prescaler or count, with kept count in 0 to 255 (3.3.4) | `a rate of T ticks a second: a 68000 at 8 MHz enters an interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it has` |
| `Start` with an empty source table | `the source has no rows: a clock reads one` |
| `Start` with source repeat row X outside 0 to R - 1 | `the source has R rows and repeats to row X` |
| `Start` with negative value V in source row J | `row J is V, and a register is 0 upward` |
| `Start` with source row width W outside 1 to 3 | `row J has W values, and a row of a source has 1 to 3` |
| `Start` with inconsistent source widths, W from row 0 and Y from the first differing row | `the source has rows of W and of Y values, and a source has one width` |
| `Start` with source width W different from kept target width U (3.2.1) | `a source of W values a row on setRn, which reads U` |
| `Start` with identity part i and source row J value V above register maximum M (3.6.3) | `a source on setRn whose row J is V, and the target is 0 to M` |
| `Start` with source row J value i above last key K of its transformation (3.6.5) | `a source on setRn whose row J is V, and a key is 0 to K` |
| `Start` or `Change` with transformation P outside 0 to G for register i (1.9) | `a mapping through transformation P, and the tune has G` |
| `Start` mapping value i of source row J to V above register maximum M | `value i of row J maps to V on setRn, and the target is 0 to M` |
| Copy from frame on setRm (3.8.4). Row N sets Rn to V above the last key K of part i on the `Start` or a `Change` on that timer | `row N sets Rn to V, which copy from frame on setRm reads, and a key is 0 to K` |
| Copy from frame on setRm. Row N sets Rn to K and part i on the `Start` or a `Change` on that timer maps K above Rn's maximum M | `row N sets Rn to K, which maps to V on setRm, and the target is 0 to M` |
| `Start` on a nonempty source with cut start F outside 0 to R - 1 | `the source has R rows and the cut begins at row F` |
| `Start` on a nonempty source with cut end L outside 0 to R - 1 | `the source has R rows and the cut ends at row L` |
| `Start` on a nonempty source with L below F | `a cut of rows F to L: a cut ends at or after the row it begins at` |
| Mapping `Change`. Value i of source row J for a `Start` on that timer exceeds last key K of the new part | `a source on setRn whose row J is V, and a key is 0 to K` |
| Mapping `Change`. Value i of source row J for a `Start` on that timer maps above its target register maximum M | `value i of row J maps to V on setRn, and the target is 0 to M` |
| Cut `Change` with L below F | `a cut of rows F to L: a cut ends at or after the row it begins at` |
| Cut `Change` with F outside 0 to R - 1 for a nonempty source started on that timer | `the source has R rows and the cut begins at row F` |
| Cut `Change` with L outside 0 to R - 1 for a nonempty source started on that timer | `the source has R rows and the cut ends at row L` |
| Sync length D outside 1 to 16 for voice V | `a sync length of D for voice V: a sync is 1 to 16 steps` |
| Claim of an explicit timer the tune already owns before the row (1.10) | `a claim of a timer the tune has already` |
| `Start` on a host-owned explicit timer at this row | `a start on a timer the host has` |
| `Change` on a host-owned explicit timer at this row | `a change on a timer the host has` |
| `Stop` on a host-owned explicit timer at this row | `a stop on a timer the host has` |
| Restore of a host-owned explicit timer at this row | `a restore of a timer the host has already` |
| Valid repeat row. Tune owns explicit Timer X after the last row, host before repeat | `the tune has Timer X after the last row, and the host before the repeat row` |
| Valid repeat row. Host owns explicit Timer X after the last row, tune before repeat | `the host has Timer X after the last row, and the tune before the repeat row` |

Check kept values and explicit timer ownership in row order from row 0
(1.10). A duplicate claim or restore leaves ownership unchanged.

- For a `Start`, use the target and parts kept after its row. Use its
  cut or the whole source (1.7). Treat copy from frame as one row with
  the values in 3.8.4.
- For a mapping `Change`, check every `Start` on that timer, earlier or
  later. Use each start's source, target and kept parts, replacing the
  parts listed by the change (3.6.5).
- For a cut `Change`, check the source of every such start (3.7.1).
- For any `Start` or a `Change` supplying a prescaler or count, check
  the rate using both values kept after that row.

**1.12 The order of the report.** Report an empty multi first. Visit
tunes in number order. Prefix each line with `tune N: ` only when
checking a multi. Prefixes accumulate.

**Per tune**

1. Check the rate, then an empty table, then the repeat row.
2. Visit transformations in number order (1.9). Prefix lines with
   `transformation F, NAME: `. Check the entry count, then entries
   outside 0 to 255 in key order. F is the transformation number and
   NAME its name, each line feed in it written as the two characters
   `\n` and each carriage return as `\r`.
3. Visit rows in order. Prefix lines with `row N: `. N in each prefix
   is the tune or row number.
4. For a repeat row in 0 to R - 1, check explicit timers A to D for
   different owners after the last row and before the repeat row.

**Per row**

1. Check registers R0 to R13.
2. Check each timer with a `Start` or `Change`, A to D, as below.
   Prefix lines with `Timer X: `, X the timer letter.
3. Check sync lengths outside 1 to 16, voices A to C.
4. For each explicit timer claimed, used or restored, A to D, prefix
   lines with `Timer X: `. Check for duplicate claim, operation under
   host ownership, then duplicate restore.

**Per timer**

1. Report an empty `Change`. For a `Start`, check source 0 to S, then
   missing kept target, prescaler and count, in that order.
2. Check any supplied count.
3. Check rate for a `Start` or a `Change` supplying prescaler or count.
   Require a kept prescaler and a kept count in 0 to 255 for this check.
4. For a `Start` with source 0 to S and a kept target, apply the source
   checks below.
5. Check mapping parts outside 0 to G in register order R0 to R13.
   Skip value checks through invalid parts.
6. For a mapping `Change`, visit each distinct combination of source,
   target and parts started on this timer, in first start order. Require
   source 0 to S, a kept target and matching width. Prefix lines with
   `start of row Z: ` for the first such start. In source row order,
   check keys above the last key and mapped values above the register
   maximum.
7. For a cut `Change`, check L below F. Visit distinct sources 0 to S
   started on this timer with a kept target, in first such start order.
   For each nonempty source, prefix lines with `start of row Z: ` for
   that first start. Check F, then L, against 0 to R - 1.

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
visit values in each source row from index 0. For a transformation with
1 to 256 entries, check the last key before lookup. Compare the selected
entry with the register maximum only for an entry in 0 to 255. Skip
lookups and key checks for other transformation lengths. Z is the row
number of the first start specified in step 6 or 7.

---

## 2. The registers

**2.1** A row sets a register to 0 to its most; outside that is an error
of the structure (1.11). R14 and R15 of the YM2149 are its I/O ports and
belong to the host; a tune reaches these fourteen:

| register | reaches | most |
|---|---|---|
| R0 | voice A's tone period, the low byte | 255 |
| R1 | voice A's tone period, the high four bits | 15 |
| R2 | voice B's tone period, the low byte | 255 |
| R3 | voice B's tone period, the high four bits | 15 |
| R4 | voice C's tone period, the low byte | 255 |
| R5 | voice C's tone period, the high four bits | 15 |
| R6 | the noise period | 31 |
| R7 | mixing, six bits | 63 |
| R8 | voice A's volume | 31 |
| R9 | voice B's volume | 31 |
| R10 | voice C's volume | 31 |
| R11 | the envelope period, the low byte | 255 |
| R12 | the envelope period, the high byte | 255 |
| R13 | the envelope shape | 15 |

**2.2 A period over two registers.** A voice's tone period is twelve bits,
the low byte in R0, R2 or R4 and the high four bits in R1, R3 or R5; the
envelope period is sixteen, the low byte in R11 and the high in R12. A row
sets either register of a pair alone (1.6).

**2.3 Volume.** In R8, R9 and R10, bits 3 to 0 are the level; bit 4 set
selects the level of the envelope generator instead, so 16 to 31 follow
the envelope.

**2.4 Mixing.** R7 is eight bits, of which a tune sets six:

| bit | selects |
|---|---|
| 0 | the tone of voice A |
| 1 | the tone of voice B |
| 2 | the tone of voice C |
| 3 | the noise of voice A |
| 4 | the noise of voice B |
| 5 | the noise of voice C |
| 6 and 7 | the directions of the two I/O ports, which belong to the host |

A set bit among bits 5 to 0 silences what it selects. A tune's value for
R7 is bits 5 to 0. Every write of R7, at a frame (4.4) or by a target at
a tick (3.1.1), writes bits 5 to 0 and leaves bits 7 and 6 as they were.

**2.5 The envelope shape.** Every R13 write restarts the envelope, even
with the same value. Write R13 whenever a row sets it unless copy from
frame leaves it to ticks (3.8.3). Every `setR13` tick writes the mapped
value (3.1.1, 3.6.4).

---

## 3. The effects

### 3.1 The targets

**3.1.1** At a tick, a target writes one source row to the registers
below. Source value i passes through the part of register i before
reaching register i (3.6). Source width must match target width (3.2.1).

| target | registers, value i of the row to register i | values a row |
|---|---|---|
| `setR0` to `setR13` | `Rn` | 1 |
| `setToneA`, `setToneB`, `setToneC` | R0 R1, R2 R3, R4 R5 | 2 |
| `setVoiceA`, `setVoiceB`, `setVoiceC` | R0 R1 R8, R2 R3 R9, R4 R5 R10 | 3 |
| `setEnvelope` | R11 R12 | 2 |
| `setBuzzer` | R11 R12 R13 | 3 |
| `setNoiseA`, `setNoiseB`, `setNoiseC` | R6 R8, R6 R9, R6 R10 | 2 |
| `syncToneA`, `syncToneB`, `syncToneC` | R0 R1, R2 R3, R4 R5, through a sync of the voice (3.9): `SetTone` with `sync` set | 2 |
| `syncVoiceA`, `syncVoiceB`, `syncVoiceC` | R0 R1 R8, R2 R3 R9, R4 R5 R10, the period through a sync of the voice (3.9), then the volume: `SetVoice` with `sync` set | 3 |

Preserve bits 7 and 6 on `setR7` writes (2.4, 3.6.4). All voices share
R6, so the latest noise tick sets the period for all three. Bit 4 of a
volume selects the envelope (2.3).

The player chooses write order subject to these rules.

- Write the twelve-bit tone period fine byte first (2.2). The
  intermediate period combines new fine and old coarse.
- Write the buzzer's sixteen-bit envelope period before its shape. The
  shape write restarts the generator at that period (2.5).
- For a *sync target*, write the period in sync order (3.9.1). For
  `SetVoice`, write volume afterwards.

**3.1.2** Targets `setR0` to `setR13` use register numbers 0 to 13.
Number the remaining targets consecutively in table order, A through C
within each group.

| Targets | Numbers |
|---|---|
| `setToneA` to `setToneC` | 14 to 16 |
| `setVoiceA` to `setVoiceC` | 17 to 19 |
| `setEnvelope` | 20 |
| `setBuzzer` | 21 |
| `setNoiseA` to `setNoiseC` | 22 to 24 |
| `syncToneA` to `syncToneC` | 25 to 27 |
| `syncVoiceA` to `syncVoiceC` | 28 to 30 |

Reserve 31 to 127 for later versions (8.2).

### 3.2 The sources

**3.2.1** A source has a name for display and reports, and a table for
playback (1.4). Every row must have the same width, 1 to 3 values,
matching every target that reads it (3.1.1, 1.11).

**3.2.2** Validate every source row through each start's mapping and every
change of the mapping on that start's timer. Identity values must fit
their target registers. Lookup keys must fit their transformations, and
selected entries must fit the registers. Violations are errors of the
structure (1.11); 3.6.5 defines these checks.

**3.2.3** Two timers can start the same source by number (1.9). Each has
an independent place (3.4.2) and cut (3.7.1).

### 3.3 The rate

**3.3.1** The timer counts down on the divided clock and ticks at zero.
For count C (3.3.3), the rate in ticks per second is

`2,457,600 / (divisor × counted(C))`.

**3.3.2** The seven prescalers, each with its divisor and the code that
selects it in the control register of a timer of the MC68901; code 0 stops
the timer.

| prescaler | divides by | control code |
|---|---|---|
| `BY_4` | 4 | 1 |
| `BY_10` | 10 | 2 |
| `BY_16` | 16 | 3 |
| `BY_50` | 50 | 4 |
| `BY_64` | 64 | 5 |
| `BY_100` | 100 | 6 |
| `BY_200` | 200 | 7 |

**3.3.3** The count is the value of the data register of the timer, 0
to 255; outside that is an error of the structure (1.11). The timer
loads the count and counts it down through zero, so counted(C), the
steps of the divided clock between two ticks, is C for 1 to 255 and 256
for 0.

**3.3.4** A rate above 125,000 ticks a second is an error of the
structure (1.11). The slowest rate, a count of 0 at a divisor of 200, is
48; a count of 1 at a divisor of 4 is 614,400, an error.

Note: a 68000 at 8 MHz spends 44 cycles entering an interrupt and 20
leaving it, and 8,000,000 divided by 64 is 125,000.

**3.3.5 A rate written to a running timer.** A count loads when the
running count reaches zero: the period in progress ends at the old
count, the next begins at the new. A prescaler divides the clock from
the write on while the running count continues: the period in progress
is counted partly at each prescaler. With `timerReset` set the timer is
stopped before the write (3.4.1), so both apply from it.

**3.3.6** How the steps of 4.3 are written to the registers of the
MC68901, the order of the count and the prescaler within one step, and
what a claim and a restore of a timer write to it are left to a later
version (8.4).

### 3.4 The two resets

**3.4.1 `timerReset`.** If set, stop the timer before writing count and
prescaler (4.3). Discard elapsed steps and start a full period at the
write. If clear, a running timer continues its period (3.3.5). Both
settings have the same effect on a stopped timer.

**3.4.2 The place.** Each timer's place is the source row to read at the
next tick. It starts at 0 (4.1). Only a tick (5.2) or step 4 of `Start`
or `Change` (4.3) can move it.

**3.4.3 `placeReset`.** If set, use the first row of the cut, 0 for the
whole table. If clear, reduce the place modulo the new source length. If
the result falls outside the cut, use its first row. `Stop` preserves
the place.

For equal lengths with the place inside the cut, the place is unchanged.
This includes a `Change` with the same bounds. Two ticks of a two-row
source remain one period apart across such a `Start`. For a new four-row
source without a cut, place 5 becomes 1.

### 3.5 A deferred start

**3.5.1** A `Start` with `deferred` set on a running timer becomes
*pending* at its frame (4.3). Save the values kept after its row (1.7).
Each timer can have one pending start until a tick performs it (5.2) or
an operation discards it (4.3).

**3.5.2** From place P, play through the last row L of the current cut,
even for a repeating source (3.7.2). The tick that reads L performs the
pending `Start` (5.2 step 4).

**3.5.3** Apply the immediate start rules (4.3) and both resets (3.4).
With `placeReset` clear, use (L + 1) modulo the new source length, or
the new cut's first row if outside it (3.4.3).

Note: for whole tables, L + 1 equals the previous length R. The table
shows the first row for new length R' and place P at the frame.

| R | R' | at its frame, `placeReset` clear | deferred, `placeReset` clear | either, `placeReset` set |
|---|---|---|---|---|
| 2 | 2 | P | 0 | 0 |
| 4 | 4 | P | 0 | 0 |
| 16 | 4 | P modulo 4 | 0 | 0 |
| 4 | 3 | P modulo 3 | 1 | 0 |
| 2 | 4 | P | 2 | 0 |
| 4 | 16 | P | 4 | 0 |

**3.5.4** On a stopped timer, perform a deferred `Start` immediately at
its frame.

**3.5.5** A `Stop` or immediate `Start` discards the pending start. A
new pending start replaces it. A `Change` updates the running effect
only, preserving the pending values and cut. Changing the running cut
moves the switch to its new last tick. Wrap (4.5) and end (4.6) preserve
pending starts.

### 3.6 Transformations and mappings

**3.6.1 Lookup tables.** A *transformation* is a name and a list of E
entries, numbered from 0. A source value k is a *key*: the value written
is `entries[k]`. E is 1 to 256, each entry is 0 to 255, and keys are 0 to
E - 1, the *last key*. An entry count or entry outside these ranges is
an error of the structure (1.11). The name is for display, reports and
equality; playback uses the entries.

**3.6.2 Comparing parts.** The *identity* writes the source value
unchanged. A transformation whose entry k equals k remains a
transformation, with its key range limited by its entry count.

A part selects a transformation of the tune's list by number (1.9).

**3.6.3 Mapping a source row.** Transformation lookups are optional. A
*mapping* maps a register to a *part*, the number of a transformation, 0
the identity. A `Start` or a `Change` sets the part of each register its
mapping lists, as a value the timer keeps (1.7); the part of every other
register is the one the timer keeps, the identity before a row sets it.
Value i of a source row reaches register i of the target through the part
of that register (3.1.1), and a part of a register the target leaves
alone is skipped.

Each effect has a part for each register. A `Start` installs the parts
the timer keeps after its row when it connects the source and target
(1.7). A `Change` with a mapping replaces the part of each register it
lists for subsequent ticks, preserving the effect's source, target, rate,
cut and place, and the parts of the other registers; a `Change` without
one preserves the parts. A deferred `Start` keeps the parts of its row
while pending; a `Change` sets the running effect alone (4.3).

**3.6.4 Applying a mapping at a tick.** Read the source row at the
place. For each value i:

1. Read value k and the part of register i of the target.
2. Through the identity, output i is k. Through a transformation,
   output i is `entries[k]`.

Pass the mapped row to the target. Output i goes to register i, with
the write order and register rules of 3.1.1.

The lookup leaves source rows and transformation entries unchanged.
Frame register writes use their row values directly. Target rules also
apply to mapped writes: R7 preserves bits 7 and 6, and each R13 write
restarts the envelope, even if the output is unchanged (2.4, 2.5).

**3.6.5 Checking mappings.** Validate a `Start` against its source and
the target the timer keeps after its row, through the parts the timer
keeps after its row. For a `Change` with a mapping, repeat the checks
against every `Start` on the same timer, including starts before and
after the change, through the parts of the change for the registers it
lists:

1. A part is 0 to the number of the tune's transformations (1.9).
2. Through the identity, each source value fits its target register.
3. Through a transformation, each source value is a key from 0 to the
   last key, and the entry at that key fits its target register.

These checks apply to every source row. Register limits constrain the
entries read by those rows; a key may exceed the register's maximum.
Failures are errors of the structure (1.11); 1.12 defines report order
and the checks omitted after another error.

Note: to scale fixed volume levels, define `Vn` as the transformation
whose entry k is k × n divided by 15, for keys 0 to 15. `V15` preserves
these levels; `V0` writes silence. Integer division discards the remainder.

| part | key 12 | key 15 |
|---|---|---|
| the identity | 12 | 15 |
| `V15` | 12 | 15 |
| `V10` | 8 | 10 |
| `V5` | 4 | 5 |
| `V0` | 0 | 0 |

**3.6.6 Uses (informative).**

- **Sample volume.** Share one sample across `setR8`, `setR9` and
  `setR10`. Separate transformations scale the levels or convert byte
  keys to fixed volume.
- **Fades.** Select successive volume tables, one per frame. Keep the
  envelope bit clear for fixed volume (2.3). The next tick uses the new
  levels at the same rate and place.
- **Pitch.** On `setVoiceA`, apply `Vn` to R8 alone. As on `setR8`, this
  changes only volume. Identity on R0 and R1 preserves the source pitch
  changes.

### 3.7 Cuts

**3.7.1 A cut.** For R source rows, require 0 ≤ F ≤ L < R (1.11). A
`Start` defaults to the *whole table*, 0 to R - 1 (1.7). A `Change` can
replace the running cut (4.3). Effects sharing a source can use
different cuts (3.2.3).

**3.7.2 The row after a row under a cut.** Advance from n to n + 1 until
L. After L, subject to a pending start (3.5.2), use this rule.

| Source | Next row |
|---|---|
| Plays once | End |
| Repeat row in F to L | Repeat row |
| Repeat row outside F to L | F |

The whole table follows 1.5.

**3.7.3 The place under a cut.** Step 4 of the first `Start` places the
next read inside the cut (3.4.3). If a `Change` moves the cut past the
current place in either direction, use the new F (4.3). Ticks advance as
in 3.7.2.

**3.7.4 Uses (informative).**

- A 256-row wave table repeating to 0 loops over 32 rows under cut 64 to
  95. Move or narrow the cut each frame without changing rate or
  mapping. Keep the place if still in range.
- For a sample that plays once, change L during playback to end at L.
- To shorten a loop while retaining its attack, keep the repeat row
  inside the cut.

In [cut.json](tunes/cut.json), `setR8` reads a 32-row triangle. The cut
starts at 0 to 15 on row 0, moves two rows per frame to 16 to 31, then
narrows to 16 to 23 and 20 to 23.

### 3.8 Copy from frame

**3.8.1 The frame value.** Each register's frame value starts at 0 (rule
4). At step 4, update it only if the row sets that register (4.4). Wrap
preserves all frame values (4.5).

**3.8.2 The source.** Source 0 in every tune repeats its single row at 0
(1.9). Its width matches any target (3.2.1). At each tick, read the
frame value of each target register in target order (3.1.1). For
example, `setR8` reads R8 and `setVoiceA` reads R0, R1 and R8.

- The place is always 0 (modulo 1, 3.4.3). The whole cut is 0 to 0
  (3.7.1).
- Each tick reads the last row, so the next tick performs any pending
  start (3.5.2).
- Apply each register's mapping part (3.6.4), including updates from
  `Change` (4.3).

**3.8.3 The frame.** If copy from frame runs on a register at step 4,
update its frame value but skip the chip write. The next tick writes the
mapped frame value (3.6.4). This includes an effect started on that row,
though a sync at start may write earlier (3.9.5). If the effect stopped
on that row, write the register normally (6.2 d). Rule 1(e) excludes
registers under copy from frame.

**3.8.4 The checks.** Use R = 1 for 1.11 and 1.12. Scan tune rows in
order and target registers in the order of 3.1.1. Check each supplied
value within register range. Report out-of-range values on their tune
row. Identity always fits. For a lookup, report a key above the last key
or an entry above the register maximum.

**3.8.5 Uses (informative).** On `setR13`, each tick restarts the
envelope with the shape set by the tune (2.5). This produces a sync
buzzer. With `setBuzzer`, the period follows the tune too. A fixed
one-row `setR13` source would require another `Start` to change shape.
See [copy-from-frame.json](conformance/tunes/copy-from-frame.json) for
`setR13`, `setBuzzer` and mapped `setVoiceB`.

### 3.9 A sync

**3.9.1 The writes.** A *sync* of a voice restarts the square of its tone
generator at a period: the frame's at a frame (3.9.3), and the row's of a
source at a tick (3.9.4) and at a start (3.9.5). A *step* of the tone
generator is 8 cycles of the chip's clock, 32 cycles of an 8 MHz 68000 on
an ST, and n is the voice's *sync length*, 1 to 16 (1.6). A sync is five
writes, in this order and at these times:

1. 2 to the fine register of the voice's period: R0 for voice A, R2 for
   voice B, R4 for voice C.
2. Less than a step after write 1, 0 to its coarse register: R1, R3 or R5.
3. Exactly 2n steps after write 1, 15 to the coarse register.
4. Less than a step after write 3, the fine value of the period.
5. Less than a step after write 4, the coarse value of the period.

The writes and their times are the same where a value of the two
registers before the sync, or of the period, is 0.

**3.9.2 The steps (informative).** In Steven Tattersall's model of the
chip, reached by experiment ([YM2149
Sync-Square](https://clarets.org/steve/projects/2021_ym2149_sync_square.html),
2021), the tone generator of a voice steps once every 8 cycles of the
chip's clock: it adds 1 to a count, and where the count is at or above the
period, a period of 0 counting as 1, it flips the square and sets the
count to 0. Across the writes of 3.9.1 the period is:

| from | to | the period | steps |
|---|---|---|---|
| write 1 | write 2 | the coarse value before the sync, with a fine value of 2 | 0 or 1 |
| write 2 | write 3 | 2, so the square flips at every second step | 2n - 1 or 2n |
| write 3 | write 4 | 3,842, a coarse value of 15 and a fine value of 2 | 0 or 1 |
| write 4 | write 5 | 3,840 and the new fine value | 0 or 1 |

On an ST the 2n steps from write 1 to write 3 are either one between
writes 1 and 2 and 2n - 1 from write 2, or 2n from write 2. A step between
writes 1 and 2 flips the square where the count reaches the period there,
and the 2n - 1 steps at 2 after it then flip it n - 1 times; where that
step leaves the square, the count is 1 or more, and those steps flip it n
times. Where the 2n steps all come from write 2, they flip the square n
times at every count. A sync therefore flips the square n times at every
count and phase. The steps from write 3 to write 5 leave the square as it
is, since their periods are above the count, 0 or 1 at write 3, and the
new period counts on from that count.

Note: on an STE the CPU's clock is 4.0053 times the chip's: 32 cycles of
the CPU are 7.98 cycles of the chip there, and the 64n cycles from write 1
to write 3 are 2n - 1 steps at about 0.27n% of the phases. Those 2n - 1
steps all come from write 2 on, and they flip the square n times where the
count at write 1 is 1 or more, and n - 1 times at a count of 0. The sync of
YMXS 0.13.1, n steps at a period of 0, missed a step at about n * 0.13% of
the syncs at every count.

**3.9.3 At a frame.** Before step 1 of 4.4, process `syncs` in A, B, C
order. Defer ticks due during the group until all syncs finish.

- If an effect runs on either period register at step 4 (6.2 d), skip
  the frame sync. This includes copy from frame. The row breaks rule
  1(f). Only a sync target can sync that voice here (3.9.4, 3.9.5).
- Otherwise use the length after this row (1.6). For each period
  register use the row's new value if present, else its previous frame
  value (3.8.1). Step 1 leaves the result in place.

**3.9.4 At a tick.** At tick step 2 (5.2), sync to the mapped period in
the source row (3.1.1). Defer other timers' ticks due during these
writes until they finish. `syncToneV` reads two values and `syncVoiceV`
three, including for copy from frame (3.8.2).

| Tick after frame step 4 | Sync length (1.6) |
|---|---|
| First, if the frame started the effect (6.2 e) | Current row |
| First, if an operation synced the voice at a start (3.9.5) | Current row |
| First, if a start was pending at step 4 (3.5) | Current row |
| First in all other cases | Previous row |
| Later ticks before the next frame | Current row |

Note: with copy from frame the first tick writes the new period and ends
the interval at the old period (3.8.3). If the frame already synced the
voice at a start, that interval uses the new period.

Note: for hard sync, run copy from frame on `syncToneA`. The timer sets
restart times and tune rows set pitch between restarts. To restart at
the previous level, choose lengths together across rows.

1. Count flips from the end of one sync's steps at period 2 to the end
   of the next's. Starting at count 1, count each time the counter
   reaches the tune period between syncs. Add n flips for the next sync
   of length n. An even total restores the previous level.
2. In normal playback a row's length applies from the second tick
   through the first tick after the next frame. The second tick follows
   a sync at the previous row's length. Check both that preceding length
   and the current one. If the timer starts a full period on this row,
   the first tick follows a start sync at the current length (3.9.5).
3. For a fractional tick interval, test both the floor and ceiling in
   whole steps. Allow the widest margin the row permits, up to 5 steps
   either way. The 68000 completes its current instruction before
   serving an interrupt. Its longest instructions last about 5 steps.

**3.9.5 At a start.** At step 5 of `Start` or `Change` (4.3), sync the
target voice at the length after the latest frame row (1.6). Use the
period the next tick will write. Read the source at the current place
through its mapping (3.1.1, 3.6.4) without advancing. For copy from
frame at a frame, combine supplied and retained frame values as in
3.9.3.

Time the sync like a tick at the start of the period. The first tick
follows one period later. Defer ticks due during the writes until they
finish.

Note: without this sync the previous period would persist until the
first tick.

**3.9.6 Uses (informative).** In `doc/conformance/tunes/sync.json` a row
syncs the three voices; copy from frame runs on `syncToneA`, and on
`syncToneC` through a mapping; a source of two rows runs on `syncToneB`;
and a row syncs voice A while Timer A runs on it, which rule 1(f) reports.
In `doc/conformance/tunes/sync-steps.json` copy from frame on `syncToneA`
syncs at 2, 8, 1 and 3 steps on rows 1 to 4; rows 0 and 4 sync voice B at
a frame at 3 and at 16 steps, row 4 voice C at 1; and row 5 has a sync
length of voice C without a sync. `doc/conformance/tunes/even-syncs.json`
is a file of version 11, whose even syncs read as sync lengths of 2
(json.md 2.4). A sync of 1 step is the technique of gwEm ([Alive
9](https://alive.atari.org/alive9/ymsamp.php), 2005) and of Tattersall,
and the hard sync of a sync target the sync square gwEm describes there.

---

## 4. What a frame does

**4.1 Before the first frame**, in order

1. Claim only the tune's implicit timers (1.10). The host retains each
   explicit timer until a row claims it (4.7).
2. Stop each claimed timer. Each is idle without a pending `Start` (3.5).
3. Set the place of every timer of the tune to row 0 (3.4.2).
4. Select row 0. Preserve the chip registers until a row sets them.

Note: the operating system runs its 200 Hz clock on Timer C. The host
can use that clock while it has Timer C.

**4.2 A frame** is one host call. Process each group of timers in
A, B, C, D order. Complete each step before the next.

1. If the tune has ended (4.6), report -1 and return.
2. Read the current row.
3. Claim all timers listed for claim (4.7). Then perform the row's
   timer operations (4.3).
4. Write the registers the row sets (4.4).
5. Restore all timers listed for restore (4.7). If this is the last
   row of a tune that plays once, mark the tune ended (4.6).
   Otherwise select the next row (1.5).
6. Report 0.

**4.3 The three operations.** Act only on timers of the tune (1.10).
Leave all other timers and their registers unchanged. A `Stop` on
another timer breaks rule 3 except at the repeat row (rule 3(a)).
A `Start` or `Change` on a timer of the tune updates the values it
keeps at this frame (1.7).

**Stop.** Stop the timer, disconnect its source and discard any pending
`Start` (3.5). Preserve the place (3.4.3). The timer remains idle
until a later `Start`.

**Deferred start on a running timer.** Replace any pending `Start`
with this one. Save the cut and the values the timer keeps after this
row. The current effect continues unchanged until a tick performs the
pending start (5.2 step 4).

**Other starts, including a start performed at a tick.** Discard any
pending `Start`. Use the target, prescaler, count and parts kept after
the row of the `Start` (1.7). Then perform these steps in order.

1. If `timerReset` is set, stop the timer.
2. Connect the source to the target on this timer through the parts and
   under the cut of the `Start` (3.6, 3.7). From this step, its ticks read
   this source under this cut and call this target through these parts
   (5).
3. Write the prescaler and count. A stopped timer starts a whole period
   at the count; a running timer continues its period (3.3.5).
4. If `placeReset` is set, set the place to the first row of the cut;
   otherwise set it to its number modulo the row count of the source
   connected, and to the first row of the cut where that row is outside the
   cut (3.4.3).
5. Where step 3 started a whole period and the effect runs on a sync
   target (3.1.1), sync the voice of that target (3.9.5).

**Change on a running timer.** Preserve any pending `Start` (3.5.5).

1. Apply step 1 of a `Start`.
2. Replace only the listed mapping parts and, if present, the cut.
3. If the `Change` sets a prescaler, a count or `timerReset`, apply
   step 3 of a `Start`. Use the new prescaler and count where supplied
   and the current values for omitted fields.
4. Apply steps 4 and 5 of a `Start` in order.

**Change on an idle timer.** Update the kept values (1.7). The timer
remains idle.

Section 8.5 leaves tick timing between steps and before 4.4 open.

**4.4 The registers.** Sync the voices the row syncs as 3.9.3 defines,
then write the registers the row sets in this order, in any order within
a step:

1. R0 to R5.
2. R6, R11 and R12.
3. R8, R9 and R10.
4. R7: bits 5 to 0 from the row, bits 7 and 6 unchanged (2.4).
5. R13, restarting the envelope even if its value is unchanged (2.5).

An absent register keeps its value. The player also writes registers
with running effects (rule 1), and leaves a register a copy-from-frame
effect runs on to the ticks (3.8.3). Each register the row sets has the
row's value as its frame value (3.8.1).

**4.5 The wrap.** After the last row, process the repeat row as usual
(1.5). The wrap preserves timer settings, including the place, mapping,
cut, pending `Start` and kept values. Rules 1(d) and 3(a) apply at the
repeat row. Perform claims and restores on every pass through a row
(4.7). A tune of R rows repeating to RR reads R rows on the first pass
and R - RR in each loop.

**4.6 The end.** A tune that plays once reads R rows in frames 0 to
R - 1. The last of these still reports 0. From frame R onwards, report
-1 and leave the row, registers and timers unchanged. Preserve all
effect settings, pending starts and kept values (1.7). Section 8.6 leaves
the handling of a running timer after the end to the host.

**4.7 A claim and a restore.** From a claim of a timer at step 3 of a
frame the tune has the timer: its interrupts are the ticks of the tune
(5), and it is idle, with no `Start` pending on it, its place and the
values it keeps (1.7) as the rows before left them. A restore at step 5
stops the timer and discards the `Start` pending on it (3.5); from the
restore the host has the timer, and the place and the values the timer
keeps remain for a later claim. An effect running at a restore has run at
step 4 of the frame, and ends with it (6.2). What a claim and a restore
write to the MC68901 is left to a later version (8.4).

Note: a player keeps the settings the host has at a claim and writes them
back at the restore after it, so the host's interrupts resume on its
handler at the host's rate.

---

## 5. What a tick does

**5.1** A timer the tune has (4.7) raises one interrupt per period.
Its prescaler and count set the rate (3.3.1). Perform 5.2 only at
this interrupt, the *tick*.

**5.2 A tick** of a running effect proceeds in order.

1. Read the source row at the place (3.4.2).
2. Apply the mapping (3.6.4). Call the target with the mapped values
   to write the registers (3.1.1).
3. If a row follows under the cut (3.7.2), advance the place to that
   row and return. A pending `Start` prevents a repeat at the last
   row L of the cut (3.5.2).
4. At the end, if a `Start` is pending, set the place to L + 1 and
   perform that start (4.3). Its step 4 uses this place. Otherwise
   stop the timer. The source has run out. The timer is idle and the
   place remains L. The register keeps the last value written until a
   tune row sets it (3.6.4). A later start with `placeReset` clear
   uses L modulo the new source length, adjusted for its cut (3.4.3).

**5.3** Read tune rows only at frames (4). A tick reads a source row.
In normal continuation the timer registers keep their values and the
timer counts the next period from its current count setting. A count
written by a `Change` applies as in 3.3.5.

**5.4** Every tick has a source connected: a timer runs from a `Start`,
and a `Change` on an idle timer leaves it idle (4.3).

---

## 6. The rules a writer satisfies

**6.1** A player assumes the four rules and writes each value as the row
or the tick has it, so a tune that breaks one plays. A breach is a warning
(6.5). A check reads the rules (6.3) of a structure free of the conditions
of 1.11; a structure with one is outside the check.

**6.2 Terms of the rules.**

- (a) An effect begins at step 2 of `Start` (4.3). It ends at the first
  `Stop`, replacement at step 2 of another `Start`, restore (4.7) or
  final tick of a nonrepeating cut (5.2 step 4). A pending `Start`
  forces the current source to play once (3.5.2). `Change` preserves the
  running effect.
- (b) The effect runs on each register its target writes (3.1.1),
  through its mapping (3.6.4).
- (c) The timer is idle between effects.
- (d) At frame step 4 (4.2), an immediate start is active and a stopped
  effect has ended. A restore ends the effect at step 5. Pending starts
  begin at tick step 4 (5.2).
- (e) Start and stop rows are the rows of `Start` and `Stop`. For a
  pending start, use the first row read after the tick that performs it.

**Rule 1: leave registers in use by an effect unchanged.**

- 1(a) Test at frame step 4. A write on the start row breaks the rule. A
  write on the stop row sets the value after the effect (6.2 d).
- 1(b) If another effect starts on the same register on the stop row,
  leave the register unchanged.
- 1(c) R13 is exempt. Frame and tick writes both restart the envelope.
- 1(d) An effect still running at wrap continues into the next pass
  (4.5). Apply 1(a) there too. On the repeat row, use `Stop` (3(a)),
  `Start`, or `Change` with a prescaler, count or `timerReset`. Other
  changes produce the same warning as omitting the operation (6.3).
- 1(e) Copy from frame is exempt. The row supplies the frame value
  (3.8).
- 1(f) A frame sync conflicts with any effect running on either period
  register at step 4, including copy from frame. Skip that sync (3.9.3).

**Rule 2: the writer determines the order of two timers writing one
register.**

- 2(a) If a second timer starts on a register already in use, write each
  tick's value in arrival order at its timer's rate.
- 2(b) The writer controls the values and order. Report the second start
  row (6.5).

**Rule 3: allow one `Stop` after each `Start`.**

- 3(a) On the repeat row, allow `Stop` on any timer, even before its
  first start.
- 3(b) Allow `Stop` after a source runs out (5.2 step 4).
- 3(c) A restore counts as a stop (4.7). Another `Stop` before the next
  `Start` breaks the rule.

Note: stopping every effect at the repeat row makes the settings on that
row apply after each wrap.

**Rule 4: set each target register before or on a copy from frame
start.**

- 4(a) Until first set, the frame value is 0 (3.8.1). A tick maps that 0
  (3.6.4).

**6.3 The check.** Scan the rows once. Each timer starts with an empty
model. Track its pending `Start` and its effect independently. An effect
records target, source, start row S and first idle row U (6.4). A
repeating source has unbounded U until a deferred start bounds it. At
row N, the effect runs if N < U. It is *reckoned* if U is bounded or
step 1 set S.

A *run* extends from S to removal or the last row. At close, report one
rule 1 line if step 3 counted any writes (6.5). Process timers A to D in
each pass. Emit lines in encounter order.

For each row N from 0 to the last, in order:

1. If the timer's effect has run out at N and a `Start` is pending,
   remove it from the pending slot. Perform it from the rule 2 checks
   in step 2(a) with S = N.
2. Process the row's operations in timer order.
   - (a) `Start`. For copy from frame, report rule 4 for each target
     register unset through N, in target order (3.1.1). If deferred on a
     running effect, replace the pending start, bound U (6.4) and finish
     this operation. Otherwise clear the pending start. Report rule 2
     for each other timer running on the target register. Close and
     remove any previous run on this timer. Install the new effect with
     S = N and U from 6.4.
   - (b) `Stop`. Clear the pending start. Close and remove any effect
     present, even if idle. If absent, report rule 3 unless N is the
     repeat row.
   - (c) `Change`. Preserve the model, run and pending start.
3. For each running effect except copy from frame, count N if the row
   sets its target register in R0 to R12. Then for each voice in
   `syncs`, A to C, report rule 1(f) for each timer running on either
   period register, including copy from frame. Finally, for each
   restored timer, clear the pending start and close and remove any
   effect (4.7).

After the last row:

4. Close every remaining run. Retain the effects and pending starts.
5. For a repeating tune, check effects running at the last row except
   copy from frame. Report rule 1(d) if the repeat row omits the
   operation or uses `Change` without prescaler or count and with
   `timerReset` clear.

**6.4 The reckoning.** A source that plays once has a start row alone; a
check reckons its end row from the rate. For a `Start` at row S under a
cut of W rows, its last row less its first plus 1, divisor D, count C,
tune rate H: U = S + F, F = (W × D × counted(C) × H + 153,600 + 2,457,599)
divided by 2,457,600, the arithmetic exact. The reckoning reads the
prescaler and the count the timer keeps after the row of the `Start` and
its cut (1.7); a `Change` leaves U unchanged. A cut of four rows at a
divisor of 4, a count of 100 and 50 Hz yields F = 1. A warning that rests
on the reckoning ends with the suffix `, which rests on how long a source
that plays once runs, reckoned from its rate`.

A deferred `Start` at row N on a timer whose effect in the model runs at N
bounds that effect: its source plays once from N (3.5.2), and U becomes the
lesser of U and N + F, F reckoned as above for the W rows of the cut of the
effect's `Start`, at its prescaler and count.

Note: 153,600 is a sixteenth of 2,457,600, allowed for a start inside its
frame; the division rounds a partial frame up. The place at row N is a row
of the cut, so the source plays W rows at most from it, and the reckoning
reads W.

**6.5 What a check reports.** Each warning is one line of the table. X
and Y are timer letters, V a voice's letter; N the row of the operation, S
the start row, F and L the first and last row of a run that set the
register, K how many did, T the repeat row. Where the third column names
the suffix, the line ends with the suffix of 6.4 under the condition
named.

| rule | condition | reported as |
|---|---|---|
| 1 | one row of the run, row F, sets the register while the effect runs (6.3), alone among the rows of the run | `row F: Timer X runs on Rn, and this row sets it`, with the suffix where the effect is reckoned |
| 1 | several rows of the run set the register while the effect runs (6.3), the first at row F, the last at row L, K of them | `rows F to L: Timer X runs on Rn from row S, and K of them set it`, with the suffix where the effect is reckoned |
| 1(f) | row N syncs voice V, and the effect of Timer X runs at step 4 on Rn, the first register of the voice's period its target writes | `row N: Timer X runs on Rn, and this row syncs voice V: the frame leaves the sync to the effect`, with the suffix where the effect is reckoned |
| 1(d) | the tune repeats to row T, the effect of Timer X runs when the last row has been read, and row T leaves Timer X alone or performs a `Change` on it with no prescaler, no count and `timerReset` clear | `the tune repeats to row T, and Timer X runs on Rn when its last row has played: the wrap resumes with the timer running from the pass before`, with the suffix where the effect is reckoned |
| 2 | a `Start` on Timer X at row N runs on a target writing Rn, on which the effect of Timer Y runs | `row N: Timer X starts on Rn, where Timer Y runs: rule 2 leaves the order of two timers writing one register to the writer`, with the suffix where the effect of Timer Y is reckoned or step 1 of 6.3 performs the `Start` |
| 3 | a `Stop` at row N on a timer whose effect is absent from the model, N other than the repeat row | `row N: Timer X stops an effect this timer has not started` |
| 4 | a `Start` of copy from frame on Timer X at row N on setRm, which writes Rn, and rows 0 to N leave Rn unset | `row N: Timer X starts copy from frame on setRm before a row sets Rn: its frame value is 0` |

For rules 1 and 2, test N < U (6.3). For rule 3, test presence in the
model. A `Stop` after U is valid (3(b)). Report a run at close, even
after warnings for later rows. Count a replacement row toward the new
run (1(a)).

Report tunes in number order. Prefix warnings with `tune N: ` only for a
multi of several tunes. Errors retain that prefix even for a one-tune
multi (1.12).

**6.6 The example.** `doc/tunes/warnings.json`: eight rows at 50 Hz
repeating to row 1; source 1 `square 15`, values 15 and 0 repeating to
row 0, and source 2 `square 12`, values 12 and 0 repeating to row 0. Row
0 sets R7 to 56 and starts source 1 on Timer A on `setR8`, divisor 200,
count 100, both resets set; rows 1 to 4 set R8 to 12; row 2 starts
source 2 on Timer B on `setR8`, divisor 200, count 120, both resets set;
row 6 performs a `Stop` on Timer C. The check reports, in this order:

    row 2: Timer B starts on R8, where Timer A runs: rule 2 leaves the order of two timers writing one register to the writer
    row 6: Timer C stops an effect this timer has not started
    rows 1 to 4: Timer A runs on R8 from row 0, and 4 of them set it
    rows 2 to 4: Timer B runs on R8 from row 2, and 3 of them set it
    the tune repeats to row 1, and Timer A runs on R8 when its last row has played: the wrap resumes with the timer running from the pass before
    the tune repeats to row 1, and Timer B runs on R8 when its last row has played: the wrap resumes with the timer running from the pass before

The rule 1 lines follow the rule 2 and rule 3 lines since their runs close
after the last row, Timer A before Timer B; the start row 2 of Timer B
counts among its rows; row 1 leaves both timers alone, so both rule 1(d)
lines are reported.

---

## 7. What a recorder reports

**7.1** Record the tune the host selects (1.2). Perform section 4,
recording each register set by a row and each timer operation. Omit
ticks, tick writes and the writes of a sync at a start (3.9.5).

**7.2 The record.** Write one JSON object per line. Start with the tune
data (7.3), then write one line per frame (7.4). Use decimal integers,
the key order below and JSON `true`, `false` and `null`. Allow spaces
only in strings. End each line with a line feed, byte 10.

**7.3 The first line** is
`{"rate":H,"timers":[...],"sources":[...],"transformations":[...]}`:
`rate` the rate of the tune H; `timers` the timers of the tune (1.10),
each as its letter `"A"` to `"D"`, in that order, `[]` where empty;
`sources` the sources of the tune (1.9) in number order, each
`{"rows":[...],"repeat":RR}` with `rows` one flat list of its values in
row order, the values of row 0 then those of row 1 and so on, a row being
one, two or three values (3.2.1): a source of the two rows (200, 1) and
(100, 2) has `"rows":[200,1,100,2]`; and RR its repeat row, or `null` for
a source that plays once; `[]` where the tune has no sources;
`transformations` the transformations of the tune (1.9) in number order,
each the list of its entries in key order, `[]` where the tune has none.

**7.4 A frame's line.** For a frame that reads a row,
`{"result":0,"w":{...},"e":{...}}`, with `"s":[...]` after `w` where the
row syncs a voice, `"lengths":{...}` after `w` and `s` where the length of
a voice after the row is other than 1, and `"claims":[...]` and
`"restores":[...]` after `w`, `s` and `lengths` where the row claims or
restores a timer, in that order: `w` the registers the row sets (4.4),
keyed by number as text, `"0"` to `"13"`, in ascending numeric order,
`"2"` before `"10"`, each with the row's value, R7's its six bits (2.4),
`{}` where empty, a register an effect runs on included (6.1), and a
register the frame leaves to the ticks of copy from frame, whose frame
value the row sets (3.8.3); `s` the voices the row syncs (1.6), each as
its letter `"A"` to `"C"`, in that order, a voice whose sync the frame
leaves out among them (3.9.3); `lengths` each voice whose length after the
row is other than 1 (1.6), keyed by its letter, in that order, with that
length; `claims` the timers the row claims and `restores` the timers it
restores (1.6), each as its letter `"A"` to `"D"`, in that order; `e` the
timers the row acts on, as the row has them, whether or not the timer is
one of the tune (4.3), keyed by letter `"A"` to `"D"`, in that order, each
with the operation as one object of the table, `{}` where empty. For the
first frame after the end (4.6), `{"result":-1}`.

Note: a deferred `Start` begins its effect at a tick (5.2), so whether copy
from frame runs at step 4 of a frame can rest on the ticks; `w` reads the
row, so a record rests on the rows alone.

| operation | object |
|---|---|
| a `Start` | `{"start":{"target":"setRn","source":S,"prescaler":P,"count":C,"timerReset":B,"placeReset":B,"deferred":B,"mapping":M,"first":F,"last":L}}` |
| a `Change` | `{"change":{"prescaler":P,"count":C,"timerReset":B,"placeReset":B,"mapping":{...},"first":F,"last":L}}`, each of `prescaler`, `count`, `mapping`, `first` and `last` where the `Change` has it |
| a `Stop` | `{"stop":{}}` |

`target` is the name of the target (3.1.2), `source` the number S of the
source (1.9), 0 for copy from frame (3.8), `prescaler` the divisor P
(3.3.2), `count` the count C (3.3.3), `timerReset` and `placeReset` the
resets (3.4), `deferred` the deferral (3.5), each B `true` or `false`, and
`first` and `last` the first row F and the last row L of the cut (3.7). A
`start` has every field: the target, the prescaler and the count the timer
keeps after the row (1.7); `mapping` M the parts the timer keeps after the
row for the registers of that target (3.6.3), 0 where each is the identity
and otherwise an array of their numbers in the order of the registers
(3.1.1), 0 the identity and n transformation n; and the cut of the
`Start`, or the whole table of its source where it has none. A `change`
has `mapping` where it lists a part: an object of the parts it lists,
keyed by register number as text, `"0"` to `"13"`, in ascending numeric
order, each with its number, as `{"8":6,"10":6}`. A deferred `Start` is
recorded at the frame of its row, as every operation is; the tick that
performs it is outside the record (7.1).

**7.5 The length.** The first line and the lines of as many frames as the
host requires, from frame 0, except that the record of a tune that plays
once ends with its `{"result":-1}` line, produced for the first frame after
the end, where the record ends. Where the host omits the count, it is one
pass and one loop of a tune that repeats and one pass and the frame after
it of a tune that plays once. One pass and one loop of a tune of R rows
repeating to RR is R + (R - RR) frames; one pass of a tune of R rows that
plays once and the frame after it is R + 1, the whole record for any number
of frames at or above R + 1. Two recorders of one tune over one number of
frames produce one record, line for line.

**7.6 The example.** One pass of `doc/tunes/example.json` (json.md 10,
csv.md 8): four rows at 50 Hz repeating to row 0, one source `square 13`,
started on Timer A on `setR8` at row 0, changed at row 1, stopped at row
3, whose stop row sets R8 to 12 within rule 1(a):

    {"rate":50,"timers":["A"],"sources":[{"rows":[13,0],"repeat":0}],"transformations":[]}
    {"result":0,"w":{"0":163,"1":2,"2":238,"7":56},"e":{"A":{"start":{"target":"setR8","source":1,"prescaler":50,"count":60,"timerReset":true,"placeReset":true,"deferred":false,"mapping":0,"first":0,"last":1}}}}
    {"result":0,"w":{"0":142,"1":12,"7":49},"e":{"A":{"change":{"prescaler":50,"count":61,"timerReset":false,"placeReset":false}}}}
    {"result":0,"w":{"0":251,"1":4},"e":{}}
    {"result":0,"w":{"0":89,"1":2,"7":56,"8":12},"e":{"A":{"stop":{}}}}

Frame 4 reads row 0 again, so its line is the second line; one pass and
one loop is eight frames (7.5).

---

## 8. What a later version defines

A player of this version is unconstrained in each item below.

**8.1** What a reader does with a file whose version is other than 3 to 14,
beyond reporting the error of the form (json.md 8.1, csv.md 5.1).

**8.2** Targets past the thirty-one: a procedure writing a register of
the MC68901, one writing other registers of the YM2149 together, and one
reading a row wider than a byte, numbered 31 to 127 (3.1.2).

**8.3** Sources of more than three values a row (3.2.1).

**8.4** How the steps of 4.3 are written to the registers of the MC68901,
the order of the count and the prescaler within one step, and what a claim
and a restore of a timer write to it (3.3.6, 4.1, 4.7).

**8.5** Whether a tick occurs between two steps of an operation or
between an operation and the register writes of a frame (4.3).

**8.6** What a host does with a timer running after the end of a tune
that plays once (4.6), and what a player performs between two tunes of
a multi (1.2).

**8.7** How a player obtains bits 7 and 6 of R7 for a write of R7 (2.4).
