# Synchronising a square wave

A *hard sync* restarts the square wave of a voice at every tick of a
timer. The timer then sets the pitch that is heard, and the tone period
the shape of the sound between two ticks. [SPEC.md](SPEC.md#39-a-sync)
defines the operation. This guide explains why it works, and has the
measurements in Hatari.

| Question | Section |
|---|---|
| How does a sync restart the wave? | [The sync](#the-sync) |
| Which length do I choose for a row? | [The restart level](#the-restart-level-and-the-sync-length) |
| What does a sync cost? | [The player](#the-player) |
| Can two voices sync at the same time? | [Two sync timers](#two-sync-timers) |
| Does it work on an STE? | [On an STE](#on-an-ste) |

Since YMXR 0.25.0 a sync is five writes, as in figures 3, 4 and 6. Before
that it was four, as in figures 8, 9 and 10. The work is in
odipar/YMXR#412 and odipar/YMXR#425.

## The tone generator

Each voice has a counter, which goes up by 1 every 8 cycles of the YM2149
clock. This is one *step*. When the counter reaches or passes the period,
the square *flips*, which is a change of its level, and the counter
returns to 0. Period 0 counts as 1.

On the ST the chip runs at 2,005,311 Hz, a quarter of the 68000 clock, so
one step is 32 processor cycles. A write of the period changes only the
next comparison. The count and the level stay as they are.

![Figure 1: the count and the square at a period of 4](square-sync/1-tone-counter.svg)

## A hard sync

The chip has no register for the count or the level, so a sync sets them
in another way. It sets the period to 2 for 2n steps. In that time the
square flips n times, for any count at the start, and the count ends at 0
or 1.

![Figure 2: a square at period 7, and the same square restarted every 30 steps](square-sync/2-hard-sync.svg)

## The sync

The number n is the *sync length*. These are the five writes of SPEC.md
3.9.1.

| Write | Register | Value | When |
|---|---|---|---|
| 1 | Fine | 2 | Start |
| 2 | Coarse | 0 | Less than a step after 1 |
| 3 | Coarse | 15 | Exactly 2n steps after 1 |
| 4 | Fine | New fine value | Less than a step after 3 |
| 5 | Coarse | New coarse value | Less than a step after 4 |

The period is 2 from write 2 to write 3, or already from write 1 where the
old coarse value was 0. Write 3 makes it 3,842, and write 4 makes it 3,840
plus the new fine value. Both are far above the count, so the level stays
the same until write 5. The voice then plays on at the new period.

![Figure 3: the period and the square through a sync of length 1 and of length 2](square-sync/3-the-sync.svg)

## Why write 3 comes 2n steps after write 1

A program cannot read where in a step the chip is. Between two writes
closer than 32 cycles there may be a step or not: at a gap of g cycles
there is one g/32 of the time. A gap of exactly 64n cycles is different,
as it always has 2n steps in it. That is the gap between write 1 and write
3. Write 2 comes 28 cycles after write 1, so either one step comes before
it and 2n - 1 after it, or all 2n come after it (figure 4).

![Figure 4: writes 1, 2 and 3 at a sync length of 1, at two phases of the step edges](square-sync/4-whole-steps.svg)

**Why does the square always flip n times?** Between writes 1 and 2
the period is the old coarse value with a fine value of 2. There are three
cases.

| Before write 2 | After write 2 at period 2 |
|---|---|
| One step reaches the period and flips the square | The remaining 2n - 1 steps flip it n - 1 more times. |
| One step leaves the count at 1 or more without a flip | The remaining steps flip it n times. |
| No step | All 2n steps follow, with n flips. |

Writes 3 to 5 are 28 cycles apart. The count is 0 or 1 at write 3 and the
periods between these writes are far higher, so the level stays the same.

**Why is the gap measured at the bus?** The chip sees a write at the bus
cycle, which is later than the start of the instruction. In odipar/YMXR#413
the starts of two instructions were 32 cycles apart in Hatari, and their
writes 24. Only about 3 in 4 syncs then had a step in that gap, and the
restart level varied. The rig therefore adds the cycles of the instruction
to each time. Measured this way the gaps are 28, 64n - 28, 28 and 28 cycles
in YMXR 0.25.0.

**What were the four writes?** In YMXS 0.12.0 to 0.13.1 a sync was coarse
0, fine 0, new fine and new coarse, with gaps of 32, 32n and 32 cycles.
Period 0 between writes 2 and 3 flipped the square once a step, for n
steps. YMXR 0.21.0 has these gaps at the bus.

## The restart level and the sync length

A clean sound needs each restart at the same level. Between two syncs the
square flips a number of times, and the sync adds n more. The level is the
same where that total is even, so an even or an odd n restores it.

A tick does not come at the exact step, however, and a flip just before or
just after it changes the total (figure 5). There are two causes.

- The timer period is a whole number of MFP clocks, which can be a
  fraction of a tone step. The interval then rounds up or down.
- The 68000 finishes its current instruction before it enters the
  interrupt. In Hatari a tick was up to about 5 steps late for this
  reason.

![Figure 5: a flip at the step where the tick is due, and the level at a tick one step early and two steps late](square-sync/5-near-a-turnover.svg)

The *margin* of a length is how many steps early or late a tick can come
and still restart at the same level. The count after a sync is 0 or 1, and
the margin of a length is the smaller of the two. A length of n + 1 has
the other parity, and moves the later flips by 2 steps. So another length
can have a wider margin. Choose the shortest length with a margin of 5
steps, and where there is none the length with the widest margin (SPEC.md
3.9.4).

For example, row 702 of `square-sync` has period 40. There every even
length restarts at the opposite level, and 5 is the shortest length with a
margin of 5 steps.

![Figure 6: the margin of each sync length at row 702 of square-sync](square-sync/6-margin-row-702.svg)

**How much do longer lengths help?** In `square-sync` (odipar/YMXR#412,
768 rows) Timer A syncs voice A by copy from frame. With lengths 1 to 16
nearly every row has the full margin, and with 1 or 2 about four in five.

| sync | lengths | rows at 5 steps of margin | rows under 1 step | rows at 0 |
|---|---|---|---|---|
| five writes | 1 or 2 | 614 of 768 | 67 | 22 |
| five writes | 1 to 16 | 757 of 768 | 0 | 0 |
| four writes, YMXS 0.12.0 | 1 or 2 | 623 of 768 | 54 | 14 |
| four writes, YMXS 0.12.0 | 1 to 16 | 756 of 768 | 0 | 0 |

With five writes and lengths 1 to 16, the other 11 rows have margins of 3
or 4 steps. The longest length is 12.

| Sequence | Long syncs | Mean n per tick | Mean steps at temporary period |
|---|---|---:|---|
| Five writes | 19 rows at 9 to 12 | 3.10 | 6.2 at period 2 |
| Four writes | 95 rows at 9 to 16 | 4.09 | 4.09 at period 0 |

A simulation of 100 passes used four writes and the tick delays of Hatari.
The square restarted at another level in 20 passes with lengths 1 to 8,
and in 1 pass with lengths 1 to 16.

## The first tick after a frame

With copy from frame a new row changes the period between two ticks. The
first tick after the frame still ends an interval at the old period, so
its sync has the length of the previous row. It writes the new period, and
the ticks after it have the length of this row. The lengths of two rows
therefore depend on each other ([SPEC.md 3.9.4](SPEC.md#39-a-sync)).

![Figure 7. During continuous playback the first tick uses the old length with the new period](square-sync/7-first-tick.svg)

In three cases the first tick has the length of the **current** row
already.

- The frame started the effect.
- `Start` or `Change` synced the voice at a start in this frame.
- A start was pending at frame step 4.

## A start

The first tick of the MFP comes one full period after a timer starts.
Until then the voice would sound at its old tone period, which is 0 after
a reset.

A `Start` or `Change` that starts a full period on a sync target therefore
syncs the voice at once, at its step 5, with the values of the next tick
and the length of the row (SPEC.md 3.9.5). The new pitch sounds from that
moment, and the first tick restarts the square one period later.

**Why at step 5, and not with the frame syncs?** Step 4 of the frame comes
later, by a time that depends on the other timers and voices. The interval
to the first tick would then be shorter than a period, and the sync length
was chosen for a whole one.

<details>
<summary>Figure 10. Starting a note with the earlier four-write sync</summary>

![Without a start sync, period 9 persists until the first tick. With a start sync, period 4 sounds immediately.](square-sync/10-start.svg)

</details>

<a id="where-each-part-is-kept"></a>
<a id="history"></a>

## Sync support by release

| Release | Result | Reference |
|---|---|---|
| YMXS 0.11.0, YMXR 0.20.0 | Odd or even sync per row | `evenSyncs`, version 14 coarse column bit 4 |
| YMXS 0.12.0 | Per-voice lengths 1 to 16, four writes, previous length on first tick, 5-step margin | SPEC.md 1.6, 3.9.1, 3.9.4, odipar/YMXS#123 and odipar/YMXS#124 |
| YMXS 0.12.0 | Length fields | JSON `syncSteps`, CSV `syncStepsA` to `syncStepsC`, record `lengths` |
| YMXR 0.21.0 | One column per voice, length minus 1 in bits 3 to 0 | Version 15, [YMXR SPEC.md §1.12.2](https://github.com/odipar/YMXR/blob/a234a0020e0cc9095b8df8bdf127e302d2086b4d/doc/SPEC.md#112-sync) |
| YMXR 0.21.0 | One bus-timed sync per tick, current row set for all sync targets in one level 7 interval, first program row at frame start | odipar/YMXR#413 and odipar/YMXR#414 |
| [RhYMe](https://rhyme.st/) song format 1.84 | Square synchronization timer mode, chip sync in editor, structure 12 export with 3.9.4 lengths | sandord/rhyme#4270 (private) |
| YMXR 0.23.0 | A start with a full period syncs at once. Up to 0.22.0 the voice kept the old period until the first tick. | SPEC.md 3.9.5, odipar/YMXR#418 |
| YMXS 0.14.0 | Five writes. Lengths chosen for the four writes have to be chosen again. | SPEC.md 3.9.1, 3.9.2 and 3.9.4 |
| YMXR 0.25.0 | Five-write tick, frame and start sync | odipar/YMXR#425, `TICKW` in `68k/player/ticks.S`, `ymxr_ssync` in `68k/player/sync.S` |
| [RhYMe](https://rhyme.st/) | Five-write lengths (3.9.4) and period 2 in the editor | sandord/rhyme#4294 |

## The player

YMXR 0.25.0 has one sync handler for each timer, `ymxr_syn0` to
`ymxr_syn3`. The frame writes the new values into the instructions of the
handler, so the tick itself has the least to do. This is a shortened
excerpt of `ticks.S`.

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

**The length.** The `bra.w` jumps into 15 pads of 64 cycles, so that n - 1
of them run. With the `nop` and the branch, write 3 then comes exactly 64n
cycles after write 1. The table `ymxr_sdisp` has the displacement of the
branch for each n - 1.

**The values.** A start or a frame writes the register numbers, the fine
and coarse values and the length into the code. The five writes themselves
leave every register of the 68000 free.

**The first tick.** The frame writes the new length to `rowl`, at level 7,
and leaves the `bra.w` as it is. The first tick therefore has the previous
length. After its five writes it copies the new one into the `bra.w`, for
the ticks after it.

This table has the cycles of the instructions of a tick in three releases.
With the entry of the interrupt and the waits for the bus, a tick of
length 1 is 300 cycles for copy from frame and 424 for a source row (YMXR,
[performance.md][ticks]).

[ticks]: https://github.com/odipar/YMXR/blob/main/doc/performance.md#the-cycles-of-a-tick-on-the-st

| Release | Cycles per extra step | Copy from frame, n = 1 | Copy, n = 16 | Source row, n = 1 | Source, n = 16 |
|---|---:|---:|---:|---:|---:|
| 0.25.0 | 64 | 192 | 1,152 | 332 | 1,292 |
| 0.24.2 | 32 | 172 | 652 | 312 | 792 |
| 0.21.0 | 32 | 380 | 860 | 394 | 874 |

On `square-sync` a tick of copy from frame is 326 cycles on average with
five writes, and 271 with four (0.24.2), each with the lengths chosen for
it.

A tick of copy from frame runs at level 6 up to its `rte`. The MFP timers
of lower priority wait until its end of interrupt, just before that.

The syncs of a frame and of a start are another routine, `ymxr_ssync` in
`sync.S`, which does use the registers of the 68000. There write 2 comes
16 cycles after write 1, and write 3 still 64n after it.

## Timing under Hatari

This section and the next two are about YMXR 0.21.0, with four writes.
These are the delays of the ticks of `square-sync` in Hatari 2.6.1.

| source | how late | what covers it |
|---|---|---|
| the instruction running at the expiry | up to about 5 steps | the margin of 5 steps |
| the frame's code at interrupt level 7 | 22 steps in odipar/YMXR#413 before the change; 2.5 steps in 0.21.0 | the row made current in one stretch of 64 cycles, against 676 |
| the tick of another timer's sync | 21.4 and 30.5 steps (see below) | none |
| a host or a program that runs with interrupts masked | without a bound; not measured | none |

## Measured

The 768 lengths in the [RhYMe](https://rhyme.st/) export
(sandord/rhyme#4270), 1 to 16, are all equal to those of the reference
calculation. The sound of the editor was compared with that of the
converted program, YMXR 0.21.0 in Hatari 2.6.1 (figure 8).

- Voice A changes its restart level only where the timer restarts, at rows
  192 and 384. The polarity of one sound against the other stays the same.
- Recordings of half a second correlate at a median |r| of 0.990, and at
  least 0.958.

![Figure 8: RhYMe's render and the Atari ST player's sound at 4.2 s and at 14.1 s](square-sync/8-rhyme-and-hatari.svg)

**CPU share of `square-sync` ticks**

| rows | ticks a second | ticks, share of the CPU | write 1 to write 4 | the pads past a length of 1 |
|---|---|---|---|---|
| all | 246 | 1.47% | 0.60% | 0.30% |
| 576 to 767 | 523 | 3.32% | 1.46% | 0.84% |

The shares are for the instructions of the ticks, without the entry of the
interrupt.

A play call is cheaper than in 0.20.0 on every sync tune of the kit. On
`sync-targets` the mean went from 7,694 to 5,750 cycles, and the peak from
10,618 to 7,178.

## Two sync timers

**Can two voices sync at the same time?** They can, but not both exactly:
a tick waits while the other runs, and then restarts its wave late.

This was measured with a variant of `square-sync` that also syncs voice B,
on Timer B with copy from frame. Its count is 3/4 of that of Timer A, its
period 3/2 of that of voice A, and its lengths follow the same rule
(figure 9).

| | latest tick | ticks more than 5 steps late | restarts at another level, at the timer's restarts too |
|---|---|---|---|
| voice A alone | 4.0 steps | 0 | 2 |
| voice A, with B | 21.4 steps | 84 | 19 |
| voice B, with A | 30.5 steps | 147 | 60 |

Every tick more than 5 steps late was due between one step before and 30
steps after the start of the other sync. Apart from the restarts of the
timer, every change of level (17 on A, 59 on B) came after an interval
more than 5 steps off the period of the timer. Timer B has the lower
priority, and waits for the whole tick of A.

![Figure 9: the latest tick in each tenth of a second, for voice A alone and for the two voices](square-sync/9-two-timers.svg)

A shorter time with interrupts masked moves the delay from one voice to
the other. After this comparison YMXR kept the whole tick masked.

| masked | voice A, restarts | voice B, restarts | cycles of a tick of copy from frame |
|---|---|---|---|
| the whole tick, as 0.21.0 | 19 to 20 | 60 to 62 | 380 at a length of 1 |
| write 1 to write 4 | 47 to 48 | 34 to 36 | 468 |
| entry to write 4 | 11 to 16 | 40 to 43 | not measured |

Two other ideas were not measured: a prediction of the collisions, since
both timers run on one MFP clock, and a choice between lengths 1 and 2 by
the time that has passed on a free timer.

## On an STE

**Does it work on an STE?** Yes, with a rare miss. The sound chip and the
68000 of an STE have separate oscillators: 8,010,613 Hz divided by 4, and
8,021,247 Hz. One step is then 32.0425 CPU cycles, slightly more than 32.

As a result the 64n cycles between writes 1 and 3 sometimes have only 2n -
1 steps in them. This is where a step falls less than 0.085n cycles before
write 1, in about 0.27n% of the phases. The square still flips n times
where the count at write 1 is 1 or more, and n - 1 times where it is 0.
The four writes missed a step in about n * 0.13% of the syncs, at any
count.

This table has the restarts at the other level in 20,000 syncs, in Hatari
2.6.1 (odipar/YMXR#425). Voice A is synced every 147 to 175 steps, and its
count is 140 to 150 at write 1.

| sync | n | STF | STE |
|---|---|---|---|
| four writes, 32, 32n and 32 cycles apart | 1 | 0 | 0.250% |
| four writes, 32, 32n and 32 cycles apart | 3 | 1 sync | 0.395% |
| four writes, 32, 32n and 32 cycles apart | 9 | 0 | 1.190% |
| four writes, 32, 32n and 32 cycles apart | 15 | 1 sync | 2.011% |
| five writes, write 3 64n cycles after write 1 | 1, 3, 9 and 15 | 0 | 0 |

At n = 1 a miss of the four writes also makes the next sync wrong, so the
rate is 2 * 0.13%.

A second program looks for the miss. About 3% of its syncs begin at count
0 with a step less than a cycle before write 1. This table has the share
of those that flip n - 1 times.

| sync | n | STF | STE |
|---|---|---|---|
| four writes | 1 | 0 of 625 | 4.0% |
| four writes | 3 | 0 of 640 | 12.9% |
| four writes | 15 | 0 of 626 | 63.7% |
| five writes | 1 | 0 of 625 | 8.7% |
| five writes | 3 | 1 of 640 | 25.5% |
| five writes | 15 | 3 of 625 | 100% |

The 1 and 3 misses on the STF are an effect of Hatari, which rounds the
clock of the steps down to 250,663 Hz, or 32.0001 cycles a step. A real STF
has one oscillator, and exactly 32 cycles.

In a tune the count at write 1 can be anything up to the period P. If all
counts are equally likely, five writes miss P / 2 times less often than
four.

These figures depend on Hatari, which has the tone generator above and
adds a wait of 4 cycles to each instruction that writes to the chip.
Neither was verified on a real STE.

## The figures

Figures 1 to 5, 7 and 10 are calculated with the tone generator above, and
figure 6 with the margin rule of SPEC.md 3.9.4. Figure 8 compares
recordings of [RhYMe](https://rhyme.st/) and of Hatari 2.6.1. Figure 9 is
from Hatari traces of the two tunes, with YMXR 0.21.0.
