# The square sync

This document is an account of the hard sync of a voice's square on the
Atari ST: what the chip does, the sync of SPEC.md 3.9, how a writer sets
its length, where the YMX repositories keep it, and what was measured
under Hatari for odipar/YMXR#412 and odipar/YMXR#425. SPEC.md 3.9 defines
the operation, and this document is informative: where the two differ,
SPEC.md is the rule.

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

A hard sync restarts the square at each tick of a timer, at one count and
one level, so the waveform repeats at the timer's rate and the period sets
its shape between two restarts (figure 2). No register of the chip sets
the count or the level. A sync sets both through the period: 2n steps at
period 2 turn the square over n times and leave a count of 0 or 1.

![Figure 2: a square at period 7, and the same square restarted every 30 steps](square-sync/2-hard-sync.svg)

## The sync

A sync of a voice with sync length n is five writes (SPEC.md 3.9.1): 2 to
the fine register, 0 to the coarse register less than a step later, 15 to
the coarse register exactly 2n steps after the first write, and then the
fine value and the coarse value, each less than a step after the write
before. From write 2 to write 3 the period is 2, and from write 1 where
the coarse value before the sync is 0, so the square turns over at every
second step. The periods from write 3 to write 5, 3,842 and then 3,840 and
the fine value, are above the count, and after write 5 the count goes on
at the new period from where the steps at period 2 left it (figure 3). The
level after a sync is the level before it, turned over n times.

![Figure 3: the period and the square through a sync of length 1 and of length 2](square-sync/3-the-sync.svg)

## Why write 3 comes 2n steps after write 1

A write lands between two step edges, and no register of the chip shows
where they fall, so a gap of g cycles between two writes, g under 32,
contains a step edge g/32 of the time. A gap of exactly 64n cycles
contains exactly 2n step edges at every phase of the edges. The player
times write 3 exactly 64n cycles after write 1 on the bus, and write 2 28
cycles after write 1, so of the 2n steps either one comes between writes 1
and 2 and 2n - 1 after write 2, or all 2n come after write 2 (figure 4).

![Figure 4: writes 1, 2 and 3 at a sync length of 1, at two phases of the step edges](square-sync/4-whole-steps.svg)

Between writes 1 and 2 the period is the coarse value before the sync with
a fine value of 2. A step there turns the square over where the count
reaches that period, and the 2n - 1 steps at period 2 after it then turn
it over n - 1 times; where that step leaves the square as it is, the count
is 1 or more, and the steps at period 2 turn it over n times. Where all 2n
steps come after write 2, they turn the square over n times at every
count. A sync therefore turns the square over n times at every count and
phase. Writes 3 to 5 are 28 cycles apart, and the steps between them leave
the square as it is: their periods are above the count, 0 or 1 at write 3.

From YMXS 0.12.0 to 0.13.1 a sync was four writes, 32, 32n and 32 cycles
apart on the bus: 0 to the coarse register, 0 to the fine register, the
fine value and the coarse value, with the period at 0 for the n steps
between writes 2 and 3, a turnover at each step. Each gap had to be a
whole number of steps. During odipar/YMXR#413 the first gap of a tick's
sync was 24 cycles on the bus, where Hatari's trace stamps, which mark the
start of an instruction, read 32. That gap contained a step edge at about
3 syncs in 4, and the square restarted at a level that changed from sync
to sync. YMXR's test rig times each gap at the bus access, the stamp plus
the cycles of the instruction: 32, 32n and 32 cycles in YMXR 0.21.0, and
28, 64n - 28, 28 and 28 in YMXR 0.25.0.

## The restart level and the sync length

A sync restarts the square at the level of the sync before where the
square turns over an even number of times between the two: at its period
from the end of the last sync's steps at period 2 to this sync, and n
times at period 2. A writer sets n so that the number is even. Where a
turnover at the period falls near the sync, one step of timing moves it
before the sync or after it, and the number changes (figure 5). Two things
move the sync against the turnovers:

- **The interval between two ticks.** A timer counts a whole number of
  periods of its clock, so the steps between two ticks are a fraction, and
  the whole steps between two syncs are its floor or its ceiling.
- **The latency of the timer's interrupt.** A 68000 serves an interrupt
  after the instruction it is running, and under Hatari a tick ran up to
  about 5 steps after its timer's expiry.

![Figure 5: a turnover at the step where the tick is due, and the level at a tick one step early and two steps late](square-sync/5-near-a-turnover.svg)

The parity of n sets whether the sync turns the square over an odd or an
even number of times, and each step of n ends the sync 2 steps later,
which moves the turnovers of the stretch after it against the next sync.
The note of SPEC.md 3.9.4 has a writer set each row's length so that the
square restarts at the level of the sync before for every interval within
5 steps either way of the timer's period, or within the widest margin a
length meets on the row. Figure 6 is the margin of each length at row 702
of `square-sync`, period 40: 5 is the shortest length at 5 steps.

![Figure 6: the margin of each sync length at row 702 of square-sync](square-sync/6-margin-row-702.svg)

On `square-sync`, the tune of odipar/YMXR#412 (768 rows, voice A synced by
copy from frame on Timer A):

| sync | lengths | rows at 5 steps of margin | rows under 1 step | rows at 0 |
|---|---|---|---|---|
| five writes | 1 or 2 | 614 of 768 | 67 | 22 |
| five writes | 1 to 16 | 757 of 768 | 0 | 0 |
| four writes, YMXS 0.12.0 | 1 or 2 | 623 of 768 | 54 | 14 |
| four writes, YMXS 0.12.0 | 1 to 16 | 756 of 768 | 0 | 0 |

With the five writes at 1 to 16 the 11 other rows meet 3 or 4 steps. The
longest length is 12, 19 rows have a length of 9 to 12, and a tick's
length is 3.10 on average, 6.2 steps at period 2; with the four writes 95
rows had a length of 9 to 16, and a tick's length was 4.09, as many steps
at period 0. With the four writes, a simulation of 100 passes of tick
lateness drawn from a Hatari run restarted the square at another level in
20 passes at lengths of 1 to 8 and in 1 at 1 to 16.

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

The sync is step 5 of a `Start` or a `Change` whose step 3 starts a whole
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
| YMXS after 0.13.1 | the five writes of a sync | SPEC.md 3.9.1 and 3.9.2 |
| YMXR 0.21.0 | the tune file's sync length columns, one a voice, the length less 1 in bits 3 to 0 | YMXR's specification, section 1.12.2, version 15 |
| YMXR 0.25.0 | the handler of a tick of a target of a sync | `68k/player/ticks.S`, macro `TICKW` |
| YMXR 0.25.0 | the sync at a frame and at a start | `68k/player/sync.S`, `ymxr_ssync` |
| RhYMe | the lengths of an export, and the same lengths in the editor's engine | sandord/rhyme#4270, a private repository |
| RhYMe | the lengths and the engine's sync for the five writes | sandord/rhyme#4294 |

## The player

In YMXR 0.25.0 one handler makes every sync of a tick, `ymxr_syn0` to
`ymxr_syn3`, one a timer, and copy from frame runs it with the row's fine
and coarse values in the immediates of writes 4 and 5. The path of a tick
of copy from frame, shortened from `ticks.S`:

```
tick:   bra.s   f1                         ; set by a start of copy from frame
f1:     move.l  #$00000200,$FFFF8800.w     ; write 1: R0 = 2
c1:     move.l  #$01000000,$FFFF8800.w     ; write 2, 28 cycles on: R1 = 0
        nop
first:  bra.w   pads+(16-n)*16             ; into the pads: n - 1 of 15
pads:   tst.l   $0008.w                    ; a pad, four tst.l, 64 cycles
        ...                                ; (15 pads)
w3:     move.b  #15,$FFFF8802.w            ; write 3, 64n after write 1: R1 = 15
f2:     move.l  #$0000ff00,$FFFF8800.w     ; write 4, 28 on: R0 = the row's fine
c2:     move.l  #$0100cc00,$FFFF8800.w     ; write 5, 28 on: R1 = the row's coarse
rowl:   move.w  #len,(first+2).l           ; the row's length, to the bra.w
        (the end of interrupt and rte)
```

- **The length.** The `bra.w` jumps into the 15 pads so that n - 1 of them
  run, and with the `nop`, the branch and write 3 that is 64n cycles from
  write 1 to write 3. A table, `ymxr_sdisp`, maps the length less 1 to the
  branch's displacement.
- **The registers.** The register numbers, the row's fine and coarse
  values and the sync length are words of the code, which a start and the
  frame write, so the five writes use no register of the 68000. Write 3 is
  a constant, so a tick writes the same registers in the same order at
  every value of the row.
- **The first tick.** At a frame the `bra.w` has the row before's length,
  and the frame writes the row's into the immediate at `rowl`, in a
  stretch at interrupt level 7. The first tick after the frame syncs at
  the row before's length and copies the row's into the `bra.w` for the
  ticks after it.
- **The cycles.** A tick of copy from frame is 192 cycles at a length of 1
  and 64 more a step, 1,152 at 16, and a tick of a source's row 332 and
  1,292. With the four writes, YMXR 0.24.2's were 172 and 652, and 312 and
  792, at 32 cycles a step; 0.21.0's 380 and 860, and 394 and 874. On
  `square-sync` a tick of copy from frame is 326 cycles on average at the
  lengths above, against 271 with the four writes of 0.24.2 at theirs.
- **The level.** The tick runs at its timer's interrupt level, 6, from its
  first instruction to its `rte` on the path of copy from frame. Its
  in-service bit is set until the end-of-interrupt write before `rte`, so
  every lower timer of the MFP waits for the whole tick.

The frame's syncs and the sync at a start make the same five writes from
the 68000's registers, `ymxr_ssync` in `sync.S`: writes 1 and 2 are 16
cycles apart there, and write 3 again 64n cycles after write 1.

## Timing under Hatari

The measurements of this section and the two after it ran on YMXR 0.21.0,
with the sync of four writes. What makes a tick late, measured on
`square-sync` under Hatari 2.6.1:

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

## On an STE

An STE clocks the chip from a separate oscillator, 8,010,613 Hz divided by
4, and the 68000 at 8,021,247 Hz, so a step is 32.0425 cycles of the
68000. The 64n cycles from write 1 to write 3 then contain 2n - 1 step
edges at about 0.27n% of the phases, where a step comes less than 0.085n
cycles before write 1. Those 2n - 1 steps all come after write 2, and they
turn the square over n times where the count at write 1 is 1 or more, and
n - 1 times at a count of 0. The sync of four writes missed a step at
period 0 at about n * 0.13% of the syncs, at every count.

Measured under Hatari 2.6.1 for odipar/YMXR#425, on a program that syncs
voice A every 147 to 175 steps at a count of 140 to 150 at write 1, the
share of 20,000 syncs that restarted the square at the other level:

| sync | n | STF | STE |
|---|---|---|---|
| four writes, 32, 32n and 32 cycles apart | 1 | 0 | 0.250% |
| four writes, 32, 32n and 32 cycles apart | 3 | 1 sync | 0.395% |
| four writes, 32, 32n and 32 cycles apart | 9 | 0 | 1.190% |
| four writes, 32, 32n and 32 cycles apart | 15 | 1 sync | 2.011% |
| five writes, write 3 64n cycles after write 1 | 1, 3, 9 and 15 | 0 | 0 |

A second program puts about 3% of its syncs at a count of 0 at write 1,
with a step less than a cycle before it. Of those syncs, the share that
turned the square over n - 1 times:

| sync | n | STF | STE |
|---|---|---|---|
| four writes | 1 | 0 of 625 | 4.0% |
| four writes | 3 | 0 of 640 | 12.9% |
| four writes | 15 | 0 of 626 | 63.7% |
| five writes | 1 | 0 of 625 | 8.7% |
| five writes | 3 | 1 of 640 | 25.5% |
| five writes | 15 | 3 of 625 | 100% |

Hatari's STF truncates the chip's clock to 250,663 Hz, a step of 32.0001
cycles, and the 1 and 3 syncs follow from that; an STF divides one
oscillator, and a step there is exactly 32 cycles. Where the count at
write 1 spreads evenly over a period P, the five writes miss P / 2 times
less often than the four on an STE. Hatari's tone generator is the model
of this document's first section, and Hatari adds a wait of 4 cycles to
each instruction that writes the chip: a recording of a real STE would
check both.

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
- **RhYMe (sandord/rhyme#4270).** The square synchronization timer
  mode at song format 1.84, the editor's engine playing the sync of the
  chip, and the export of structure 12 with the lengths of the 3.9.4 note.
- **odipar/YMXR#418.** A `Start` or a `Change` that starts a whole period
  of a timer running a sync target syncs the voice at once (SPEC.md
  3.9.5); in YMXS 0.12.0 the voice kept the period it had before the start
  until the first tick.
- **odipar/YMXR#425 and YMXR 0.25.0.** The five writes of 3.9.1: the
  period at 2 for 2n steps, write 3 exactly 64n cycles after write 1, so
  that a sync on an STE misses a step at a count of 0 at write 1 alone.
- **RhYMe (sandord/rhyme#4294, open).** The lengths of the 3.9.4 note for
  the five writes, and the editor's engine playing the period at 2.

## The figures

Figures 1 to 5, 7 and 10 are drawn from the tone counter of this
document's first section, figure 6 from the margin rule of the 3.9.4 note,
figure 8 from RhYMe's render and a recording of Hatari 2.6.1, and figure 9
from Hatari traces of the two tunes on YMXR 0.21.0. Figures 3, 4 and 6 show
the sync of five writes, and figures 8, 9 and 10 the sync of four.
