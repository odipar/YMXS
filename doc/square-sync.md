# The square sync

This document is an account of the hard sync of a voice's square on the
Atari ST: what the chip does, the sync of SPEC.md 3.9, how a writer sets
its length, where the YMX repositories keep it, and what was measured
under Hatari for odipar/YMXR#412. SPEC.md 3.9 defines the operation, and
this document is informative: where the two differ, SPEC.md is the rule.

## The tone generator

A voice of the YM2149 is a counter and a square. At each step, 8 cycles of
the chip's clock, the count goes up by 1, and at a count of the period or
more the square turns over and the count is 0 (figure 1). A period of 0
counts as 1. On the ST the chip's clock is 2,005,311 Hz, a quarter of the
68000's, so a step is 32 cycles of the 68000. A write of a period sets the
number the next step compares the count with, and leaves the count and the
level as they are.

![Figure 1: the count and the square at a period of 4](square-sync/1-tone-counter.svg)

## A hard sync

A hard sync restarts the square at each tick of a timer, at count 0 and at
one level, so the waveform repeats at the timer's rate and the period sets
its shape between two restarts (figure 2). No register of the chip sets
the count or the level. A sync sets the count to 0 through the period, and
the level through the number of steps the period is 0.

![Figure 2: a square at period 7, and the same square restarted every 30 steps](square-sync/2-hard-sync.svg)

## The sync

A sync of a voice with sync length n is four writes (SPEC.md 3.9.1): 0 to
the coarse register, one step later 0 to the fine register, n steps later
the fine value, and one step after it the coarse value. Between the first
two writes the period is the fine value alone, for one step. At each of
the n steps at period 0 the count is 0 and the square turns over, and
after the last write the count starts from 0 at the new period (figure 3).
The level after a sync is the level before it, turned over n times.

![Figure 3: the period and the square through a sync of length 1 and of length 2](square-sync/3-the-sync.svg)

## Why each gap is a whole number of steps

A step that reads a period of 0 sets the count to 0 and turns the square
over, and a step that reads another period counts on. A write lands
between two step edges, and no register of the chip shows where they fall,
so a gap of g cycles between two writes, g under 32, contains a step edge
g/32 of the time (figure 4). A gap of exactly 32 cycles contains exactly
one step edge, and a gap of 32n cycles exactly n, at every phase of the
edges. The player times each gap on the bus: 32, 32n and 32 cycles from
one write's bus access to the next.

![Figure 4: two writes 14 cycles apart, and two writes 32 cycles apart, against the step edges](square-sync/4-whole-steps.svg)

During odipar/YMXR#413 the first gap of a tick's sync was 24 cycles on the
bus, where Hatari's trace stamps, which mark the start of an instruction,
read 32. That gap contained a step edge at about 3 syncs in 4, and the
square restarted at a level that changed from sync to sync. YMXR's test
rig now times each gap at the bus access, the stamp plus the cycles of the
instruction, and YMXR 0.21.0's sync is 32, 32n and 32 cycles on the bus.

## The restart level and the sync length

A sync restarts the square at the level of the sync before where the
square turns over an even number of times between the two: at its period
from the last sync to this one, and n times at period 0. A writer sets n
so that the number is even. Where a turnover at the period falls near the
sync, one step of timing moves it before the sync or after it, and the
number changes (figure 5). Two things move the sync against the turnovers:

- **The interval between two ticks.** A timer counts a whole number of
  periods of its clock, so the steps between two ticks are a fraction, and
  the whole steps between two syncs are its floor or its ceiling.
- **The latency of the timer's interrupt.** A 68000 serves an interrupt
  after the instruction it is running, and under Hatari a tick ran up to
  about 5 steps after its timer's expiry.

![Figure 5: a turnover at the step where the tick is due, and the level at a tick one step early and two steps late](square-sync/5-near-a-turnover.svg)

The parity of n sets whether the square turns over in the sync, and a
longer n ends the stretch at the period earlier, which moves the sync away
from a turnover. The note of SPEC.md 3.9.4 has a writer set each row's
length so that the square restarts at the level of the sync before for
every interval within 5 steps either way of the timer's period, or within
the widest margin a length meets on the row. Figure 6 is the margin of
each length at row 702 of `square-sync`, period 40: 7 is the shortest
length at 5 steps.

![Figure 6: the margin of each sync length at row 702 of square-sync](square-sync/6-margin-row-702.svg)

On `square-sync`, the tune of odipar/YMXR#412 (768 rows, voice A synced by
copy from frame on Timer A):

| lengths | rows at 5 steps of margin | rows under 1 step | rows at 0 |
|---|---|---|---|
| 1 or 2 | 623 of 768 | 54 | 14 |
| 1 to 16 | 756 of 768 | 0 | 0 |

At 1 to 16 the 12 other rows meet 2 to 4 steps. 95 rows have a length of 9
to 16, and a tick's length is 4.09 on average. A simulation of 100 passes
of tick lateness drawn from a Hatari run restarts the square at another
level in 20 passes at lengths of 1 to 8 and in 1 at 1 to 16.

## The first tick after a frame

Under copy from frame a tick writes the row's period, so the stretch the
first tick after a frame ends ran at the row before's period. That tick
syncs at the row before's length, and the ticks after it at the row's
(figure 7, SPEC.md 3.9.4). Where the frame's row starts the effect, or a
start is pending on the timer at step 4, the first tick syncs at the row's
length. A row's length is then part of the next row's condition, and a
writer sets the lengths of all rows together.

![Figure 7: the ticks around a frame, and the length each one syncs at](square-sync/7-first-tick.svg)

## A start

A sync target syncs its voice at a tick, and an MFP timer interrupts first
one full period after its start. Until that tick the voice keeps the
period it had before the start, 0 after a reset of the chip (figure 10,
upper). So a start or a restart of a timer whose effect runs on a sync
target syncs the voice at once, as a tick would at the start of the
period, to the values the next tick writes (SPEC.md 3.9.5). The voice then
plays the row's period from the start, and the first tick restarts the
square one period after that sync, as each tick does after the one before
(figure 10, lower).

The sync is step 5 of a `Start` or a `Retune` whose step 3 starts a whole
period. At step 4 of the frame the operations of later timers and the
syncs of earlier voices would come between the start of the timer and the
sync, a stretch that varies with the row, and the first tick would not be
a whole number of periods from the sync. The stretch to the first tick
follows a sync at the row's length, the condition a writer sets on the
row's later ticks.

![Figure 10: a start of a sync target, without and with the sync at a start](square-sync/10-start.svg)

## Where each part is kept

| repository | part | where |
|---|---|---|
| YMXS 0.12.0 | a row's sync length of each voice, 1 to 16 | SPEC.md 1.6 and 3.9 |
| YMXS 0.12.0 | the forms of a sync length | JSON `syncSteps`, CSV `syncStepsA` to `syncStepsC`, the record's `lengths` |
| YMXR 0.21.0 | the tune file's sync length columns, one a voice, the length less 1 in bits 3 to 0 | YMXR's specification, section 1.12.2, version 15 |
| YMXR 0.21.0 | the handler of a tick of a target of a sync | `68k/player/ticks.S`, macro `TICKW` |
| RhYMe | the lengths of an export, and the same lengths in the editor's engine | sandord/rhyme#4270, a private repository |

## The player

In YMXR 0.21.0 one handler makes every sync of a tick, `ymxr_syn0` to
`ymxr_syn3`, one a timer, and copy from frame runs it with its two places
at the voice's frame values. The path of a tick, shortened from `ticks.S`:

```
        movem.l d0/d2/a0,-(sp)
        (the coarse place into a0)
        move.l  #$01000000,d0              ; the coarse register
        movep.w 0(a0),d0                   ; and the row's coarse
        (the fine place into a0)
        move.l  #$00000000,d2              ; the fine register, 0
        move.l  #$01000000,$FFFF8800.w     ; write 1: coarse 0
        nop
        nop
        nop
        move.l  d2,$FFFF8800.w             ; write 2, 32 cycles on: fine 0
        bra.w   w3                         ; into the pads: n - 1 of 15
        lsl.l   #8,d2                      ; a pad, 32 cycles (15 times)
        addq.l  #1,d2
w3:     move.b  (a0),$FFFF8802.w           ; write 3, 32n on: the fine
        nop
        nop
        nop
        move.l  d0,$FFFF8800.w             ; write 4, 32 on: the coarse
        move.w  #len,(first+2).l           ; the row's length, to the bra.w
        movem.l (sp)+,d0/d2/a0
```

- **The length.** The `bra.w` jumps into the 15 pads so that n - 1 of them
  run, and with the branch and write 3 that is 32n cycles from write 2 to
  write 3. A table, `ymxr_sdisp`, maps the length less 1 to the branch's
  displacement.
- **The first tick.** At a frame the `bra.w` has the row before's length,
  and the frame writes the row's into the immediate after write 4, in a
  stretch at interrupt level 7. The first tick after the frame syncs at
  the row before's length and copies the row's into the `bra.w` for the
  ticks after it.
- **The cycles.** A tick of copy from frame is 380 cycles at a length of 1
  and 32 more a step, 860 at 16, and a tick of a source's row 394 and 874.
  In 0.20.0 the first was 126 to 158 cycles and the second 232 to 264 on
  the heads the frame wrote, and 328 to 406 on its general head.
- **The level.** The tick runs at its timer's interrupt level, 6, from its
  first instruction, and on the loop path, which copy from frame runs, to
  its `rte`. Its in-service bit is set until the end-of-interrupt write
  before `rte`, so every lower timer of the MFP waits for the whole tick.

## Timing under Hatari

What makes a tick late, measured on `square-sync` under Hatari 2.6.1:

| source | how late | what covers it |
|---|---|---|
| the instruction running at the expiry | up to about 5 steps | the margin of 5 steps |
| the frame's code at interrupt level 7 | 22 steps in odipar/YMXR#413 before the change; 2.5 steps in 0.21.0 | the row made current in one stretch of 64 cycles, against 676 |
| the tick of another timer's sync | 21.4 and 30.5 steps (see below) | none |
| a host or a program that runs with interrupts masked | without a bound; not measured | none |

## Measured

The export of `square-sync` from sandord/rhyme#4270 at lengths of 1 to 16
converts through YMXR 0.21.0's tools to a program, and its lengths equal
those of the rule's reference computation on all 768 rows. RhYMe's engine
renders the song, and Hatari 2.6.1 plays the program (figure 8):

- Both restart voice A's square at a level other than the sync before's at
  rows 192 and 384 alone, where the timer restarts, and the relative
  polarity of the two squares stays the same through the song.
- The two recordings correlate at a median |r| of 0.990 over half seconds,
  the least 0.958.

![Figure 8: RhYMe's render and the Atari ST player's sound at 4.2 s and at 14.1 s](square-sync/8-rhyme-and-hatari.svg)

The share of the CPU the ticks of `square-sync` use:

| rows | ticks a second | ticks, share of the CPU | write 1 to write 4 | the pads past a length of 1 |
|---|---|---|---|---|
| all | 246 | 1.47% | 0.60% | 0.30% |
| 576 to 767 | 523 | 3.32% | 1.46% | 0.84% |

A play call costs fewer cycles than in 0.20.0 on every sync tune of YMXR's
kit, `sync-targets` 5,750 on average and 7,178 at most against 7,694 and
10,618.

## Two sync timers

A tune of two sync timers, built from `square-sync`, syncs voice B from
Timer B by copy from frame, at the count of Timer A times 3/4 and the
period of voice A times 3/2, with its lengths set by the same rule. Under
Hatari each timer's tick waits for the other's (figure 9):

| | latest tick | ticks more than 5 steps late | restarts at another level, at the timer's restarts too |
|---|---|---|---|
| voice A alone | 4.0 steps | 0 | 2 |
| voice A, with B | 21.4 steps | 84 | 19 |
| voice B, with A | 30.5 steps | 147 | 60 |

Every tick more than 5 steps late expires within 30 steps after the other
voice's sync starts, or a step before it. Each restart at another level
away from the timer's restarts follows an interval more than 5 steps off
the timer's period: 17 of voice A and 59 of voice B. Timer B ranks below
Timer A in the MFP, so a tick of B waits for the whole of a tick of A.

![Figure 9: the latest tick in each tenth of a second, for voice A alone and for the two voices](square-sync/9-two-timers.svg)

A player that masks the other timers only from write 1 to write 4 was
measured and not adopted:

| masked | voice A, restarts | voice B, restarts | cycles of a tick of copy from frame |
|---|---|---|---|
| the whole tick, as 0.21.0 | 19 to 20 | 60 to 62 | 380 at a length of 1 |
| write 1 to write 4 | 47 to 48 | 34 to 36 | 468 |
| entry to write 4 | 11 to 16 | 40 to 43 | not measured |

Two syncs at once cannot both be exact, so the masking moves the wait from
one voice to the other. Two ways remain for a later version: a writer that
predicts the ticks that meet, from the two timers on one clock of the MFP,
and sets the lengths for them; or a tick that reads a free-running timer
for the time since its last sync and sets a length of 1 or 2 from it.

## History

- **YMXS 0.11.0 and YMXR 0.20.0.** A sync is odd or even by the row
  (`evenSyncs`, and in YMXR version 14 bit 4 of a coarse column).
- **YMXS 0.12.0 (odipar/YMXS#123, odipar/YMXS#124).** A row's sync length
  of each voice, 1 to 16; the four writes of 3.9.1; the first tick after a
  frame at the row before's length; the note of 3.9.4 with its margin of 5
  steps.
- **YMXR 0.21.0 (odipar/YMXR#413, odipar/YMXR#414).** Version 15's sync
  length columns; one sync sequence for every tick; the gaps timed on the
  bus; the row made current at the targets of a sync in one stretch at
  level 7; the program's first row at the start of a frame.
- **RhYMe (sandord/rhyme#4270, open).** The square synchronization timer
  mode at song format 1.84, the editor's engine playing the sync of the
  chip, and the export of structure 12 with the lengths of the 3.9.4 note.
- **odipar/YMXR#418.** A `Start` or a `Retune` that starts a whole period
  of a timer running a sync target syncs the voice at once (SPEC.md
  3.9.5); in YMXS 0.12.0 the voice kept the period it had before the start
  until the first tick.

## The figures

Figures 1 to 5, 7 and 10 are drawn from the tone counter of this
document's first section, figure 6 from the margin rule of the 3.9.4 note,
figure 8 from RhYMe's render and a recording of Hatari 2.6.1, and figure 9
from Hatari traces of the two tunes on YMXR 0.21.0.
