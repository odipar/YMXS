# Synchronising a square wave

A hard sync restarts a voice's square wave on a timer tick. The
timer sets the repeat rate. The tone period shapes the sound between
ticks. [SPEC.md](SPEC.md#39-a-sync) defines the operation. This guide
explains the timing and the Hatari results for odipar/YMXR#412 and
odipar/YMXR#425.

Figures 3, 4 and 6 show the five-write sequence. Figures 8, 9 and 10
show the earlier four-write sequence.

## The tone generator

Each voice has a counter. Every 8 YM2149 clock cycles, the counter
advances by 1. When it reaches or exceeds the period, the square
changes level and the counter returns to 0. Period 0 counts as 1.

On the ST the chip runs at 2,005,311 Hz, a quarter of the 68000 clock.
One step spans 32 processor cycles. Writing the period changes the next
comparison and preserves the count and level.

![Figure 1: the count and the square at a period of 4](square-sync/1-tone-counter.svg)

## A hard sync

The chip lacks a direct write to the count or level. Instead, use
period 2 for 2n steps. The square changes level n times and the count
ends at 0 or 1.

![Figure 2: a square at period 7, and the same square restarted every 30 steps](square-sync/2-hard-sync.svg)

## The sync

For sync length n, perform the five writes of SPEC.md 3.9.1.

| Write | Register | Value | When |
|---|---|---|---|
| 1 | Fine | 2 | Start |
| 2 | Coarse | 0 | Less than a step after 1 |
| 3 | Coarse | 15 | Exactly 2n steps after 1 |
| 4 | Fine | New fine value | Less than a step after 3 |
| 5 | Coarse | New coarse value | Less than a step after 4 |

The period is 2 from write 2 until write 3. If the old coarse value
was 0, this interval begins at write 1. Writes 3 and 4 raise the
period to 3,842 and then 3,840 plus the fine value. Both exceed the
count. After write 5 counting continues at the new period.

![Figure 3: the period and the square through a sync of length 1 and of length 2](square-sync/3-the-sync.svg)

## Why write 3 comes 2n steps after write 1

The chip does not expose the step phase. A gap of g cycles below 32
contains a step edge g/32 of the time. Exactly 64n cycles always contain
2n edges. On the bus, write 2 follows write 1 by 28 cycles and write 3 by
64n. Either one edge precedes write 2 and 2n - 1 follow it, or all 2n
follow it (figure 4).

![Figure 4: writes 1, 2 and 3 at a sync length of 1, at two phases of the step edges](square-sync/4-whole-steps.svg)

**Why does the square always turn over n times?** Between writes 1 and 2
the old coarse value combines with fine 2.

| Before write 2 | After write 2 at period 2 |
|---|---|
| One step reaches the period and toggles the square | The remaining 2n - 1 steps toggle it n - 1 more times. |
| One step leaves the count at 1 or more without a toggle | The remaining steps toggle it n times. |
| No step | All 2n steps follow, producing n toggles. |

Writes 3 to 5 are 28 cycles apart. Their interim periods exceed the count
of 0 or 1 at write 3, so the level stays constant.

**Why measure at the bus?** YMXS 0.12.0 to 0.13.1 used four writes, coarse
0, fine 0, new fine and new coarse. Gaps of 32, 32n and 32 cycles aligned
to whole steps. Period 0 between writes 2 and 3 produced one turnover per
step for n steps.

In odipar/YMXR#413 Hatari instruction starts placed the first gap at 32
cycles. Bus accesses were 24 cycles apart. Only about 3 in 4 syncs
included an edge, so restart levels varied. The rig adds instruction
cycles to each stamp. Bus gaps measured 32, 32n and 32 cycles in YMXR
0.21.0 and 28, 64n - 28, 28 and 28 in YMXR 0.25.0.

## The restart level and the sync length

To restart at the same level, choose n so that the normal flips
since the last sync plus n flips at period 2 total an even number.

A one-step shift can move a flip across the boundary (figure 5).

- Whole MFP clock periods can span a fractional number of tone steps.
  The actual interval rounds up or down.
- The 68000 finishes its current instruction before servicing the
  interrupt. In Hatari this delayed ticks by up to about 5 steps.

![Figure 5: a turnover at the step where the tick is due, and the level at a tick one step early and two steps late](square-sync/5-near-a-turnover.svg)

Increasing n by one reverses parity and delays subsequent flips by
2 steps. Prefer lengths that preserve the level within ±5 steps of
the timer period. Otherwise maximise that margin (SPEC.md 3.9.4).
At row 702 of `square-sync` (period 40), even lengths restart the
square at the opposite level. Length 5 is the shortest with a 5-step
margin.

![Figure 6: the margin of each sync length at row 702 of square-sync](square-sync/6-margin-row-702.svg)

In `square-sync` (odipar/YMXR#412, 768 rows), Timer A syncs voice A
by copy from frame.

| sync | lengths | rows at 5 steps of margin | rows under 1 step | rows at 0 |
|---|---|---|---|---|
| five writes | 1 or 2 | 614 of 768 | 67 | 22 |
| five writes | 1 to 16 | 757 of 768 | 0 | 0 |
| four writes, YMXS 0.12.0 | 1 or 2 | 623 of 768 | 54 | 14 |
| four writes, YMXS 0.12.0 | 1 to 16 | 756 of 768 | 0 | 0 |

With five writes and lengths 1 to 16, the other 11 rows had margins
of 3 or 4 steps. The longest sync used length 12.

| Sequence | Long syncs | Mean n per tick | Mean steps at temporary period |
|---|---|---:|---|
| Five writes | 19 rows at 9 to 12 | 3.10 | 6.2 at period 2 |
| Four writes | 95 rows at 9 to 16 | 4.09 | 4.09 at period 0 |

In 100 simulated passes with four writes and Hatari tick delays,
the square restarted at a different level in 20 passes with lengths
1 to 8 and in 1 pass with lengths 1 to 16.

## The first tick after a frame

During continuous copy from frame, the first tick ends the interval
at the old period and writes the new period. Use the previous row's
sync length for that tick and the current length for later ticks.
Choose lengths across rows together
([SPEC.md 3.9.4](SPEC.md#39-a-sync)).

![Figure 7. During continuous playback the first tick uses the old length with the new period](square-sync/7-first-tick.svg)

Use the **current** length from the first tick if any of these apply.

- The frame started the effect.
- `Start` or `Change` synced the voice at a start in this frame.
- A start was pending at frame step 4.

## A start

The first MFP tick comes one full period after start. Until then the
old tone period would sound (0 after reset).

If step 3 of `Start` or `Change` starts a full timer period on a sync
target, sync immediately at operation step 5 using the next tick's
values and the row's length (SPEC.md 3.9.5). The new pitch sounds
at once. The first tick restarts the square one timer period later.

Waiting until frame step 4 would introduce a variable delay for later
timers and earlier voices. The interval to the first tick would then
lose the whole-period timing used to choose the sync length.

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
| RhYMe song format 1.84 | Square synchronization timer mode, chip sync in editor, structure 12 export with 3.9.4 lengths | sandord/rhyme#4270 (private) |
| YMXR #418 | Full-period starts sync immediately. YMXS 0.12.0 retained the old period until the first tick. | SPEC.md 3.9.5, odipar/YMXR#418 |
| YMXS after 0.13.1 | Five writes | SPEC.md 3.9.1 and 3.9.2 |
| YMXR 0.25.0 | Five-write tick, frame and start sync | odipar/YMXR#425, `TICKW` in `68k/player/ticks.S`, `ymxr_ssync` in `68k/player/sync.S` |
| RhYMe | Five-write lengths (3.9.4) and period 2 in the editor | sandord/rhyme#4294 |

## The player

YMXR 0.25.0 uses one sync handler per timer (`ymxr_syn0` to `ymxr_syn3`).
Copy from frame patches fine and coarse into writes 4 and 5. This excerpt
shortens `ticks.S`.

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

`ymxr_sdisp` maps n - 1 to a `bra.w` displacement. With the `nop`,
branch and write 3, executing n - 1 of 15 pads puts write 3 exactly
64n cycles after write 1.

Starts and frames patch register numbers, fine and coarse values
and length into the code. The five writes use no 68000 registers.
Write 3 is constant. Register order is independent of row values.

At level 7 the frame patches `rowl` with the new length, leaving the
previous length in `bra.w`. The first tick uses that branch and
patches it for later ticks.

| Release | Cycles per extra step | Copy from frame, n = 1 | Copy, n = 16 | Source row, n = 1 | Source, n = 16 |
|---|---:|---:|---:|---:|---:|
| 0.25.0 | 64 | 192 | 1,152 | 332 | 1,292 |
| 0.24.2 | 32 | 172 | 652 | 312 | 792 |
| 0.21.0 | 32 | 380 | 860 | 394 | 874 |

On `square-sync`, copy from frame averaged 326 cycles with five
writes and 271 with four (0.24.2), each at its corresponding lengths.

Copy ticks run at level 6 through `rte`. The in-service bit blocks
lower MFP timers until the end-of-interrupt write before `rte`.
Frame and start syncs use 68000 registers (`ymxr_ssync`, `sync.S`).
Writes 1 and 2 are 16 cycles apart. Write 3 still follows 1 by 64n.

## Timing under Hatari

This section and the next two cover four writes in YMXR 0.21.0.
Tick delays on `square-sync` in Hatari 2.6.1 follow.

| source | how late | what covers it |
|---|---|---|
| the instruction running at the expiry | up to about 5 steps | the margin of 5 steps |
| the frame's code at interrupt level 7 | 22 steps in odipar/YMXR#413 before the change; 2.5 steps in 0.21.0 | the row made current in one stretch of 64 cycles, against 676 |
| the tick of another timer's sync | 21.4 and 30.5 steps (see below) | none |
| a host or a program that runs with interrupts masked | without a bound; not measured | none |

## Measured

All 768 lengths (1 to 16) in the RhYMe export (sandord/rhyme#4270)
matched the reference calculation. Comparing the editor render with
the converted YMXR 0.21.0 program in Hatari 2.6.1 (figure 8) showed

- Voice A changed restart level only on timer restarts at rows 192
  and 384. Relative polarity stayed constant.
- Half-second recordings correlated at median |r| 0.990, minimum 0.958.

![Figure 8: RhYMe's render and the Atari ST player's sound at 4.2 s and at 14.1 s](square-sync/8-rhyme-and-hatari.svg)

**CPU share of `square-sync` ticks**

| rows | ticks a second | ticks, share of the CPU | write 1 to write 4 | the pads past a length of 1 |
|---|---|---|---|---|
| all | 246 | 1.47% | 0.60% | 0.30% |
| 576 to 767 | 523 | 3.32% | 1.46% | 0.84% |

Play cost fell on every kit sync tune from 0.20.0. On `sync-targets`
mean cycles fell from 7,694 to 5,750 and peak from 10,618 to 7,178.

## Two sync timers

A `square-sync` variant added voice B on Timer B via copy from frame,
using 3/4 of Timer A's count, 3/2 of voice A's period and the same
length rule. In Hatari each tick waited for the other (figure 9).

| | latest tick | ticks more than 5 steps late | restarts at another level, at the timer's restarts too |
|---|---|---|---|
| voice A alone | 4.0 steps | 0 | 2 |
| voice A, with B | 21.4 steps | 84 | 19 |
| voice B, with A | 30.5 steps | 147 | 60 |

Every tick over 5 steps late expired between one step before and
30 steps after the other sync began. Outside timer restarts, all
level changes (17 on A, 59 on B) followed intervals over 5 steps
off the timer period. Lower-priority B waits for A's entire tick.

![Figure 9: the latest tick in each tenth of a second, for voice A alone and for the two voices](square-sync/9-two-timers.svg)

Shorter masking redistributed delays. YMXR retained whole-tick
masking in this comparison.

| masked | voice A, restarts | voice B, restarts | cycles of a tick of copy from frame |
|---|---|---|---|
| the whole tick, as 0.21.0 | 19 to 20 | 60 to 62 | 380 at a length of 1 |
| write 1 to write 4 | 47 to 48 | 34 to 36 | 468 |
| entry to write 4 | 11 to 16 | 40 to 43 | not measured |

Simultaneous syncs cannot both be exact. These measurements exclude
collision prediction on the shared MFP clock and selection of length
1 or 2 by elapsed time on a free-running timer.

## On an STE

Separate oscillators drive the chip (8,010,613 Hz divided by 4) and
68000 (8,021,247 Hz). One step spans 32.0425 CPU cycles.

In about 0.27n% of phases, a step falls less than 0.085n cycles
before write 1. Only 2n - 1 edges then fit the 64n cycles to write 3,
all after write 2. The square flips n times for initial count ≥ 1
and n - 1 times at count 0. Four writes missed a period 0 step in
about n * 0.13% of syncs at any count.

Hatari 2.6.1 (odipar/YMXR#425), voice A every 147 to 175 steps,
count 140 to 150 at write 1. The table reports restarts at the
other level over 20,000 syncs.

| sync | n | STF | STE |
|---|---|---|---|
| four writes, 32, 32n and 32 cycles apart | 1 | 0 | 0.250% |
| four writes, 32, 32n and 32 cycles apart | 3 | 1 sync | 0.395% |
| four writes, 32, 32n and 32 cycles apart | 9 | 0 | 1.190% |
| four writes, 32, 32n and 32 cycles apart | 15 | 1 sync | 2.011% |
| five writes, write 3 64n cycles after write 1 | 1, 3, 9 and 15 | 0 | 0 |

In a second program about 3% of syncs began at count 0 with a step
less than a cycle before write 1. Of these, the following shares
produced n - 1 flips.

| sync | n | STF | STE |
|---|---|---|---|
| four writes | 1 | 0 of 625 | 4.0% |
| four writes | 3 | 0 of 640 | 12.9% |
| four writes | 15 | 0 of 626 | 63.7% |
| five writes | 1 | 0 of 625 | 8.7% |
| five writes | 3 | 1 of 640 | 25.5% |
| five writes | 15 | 3 of 625 | 100% |

The 1 and 3 misses on Hatari's STF follow from truncating the chip
clock to 250,663 Hz (32.0001 cycles per step). A physical STF uses
one oscillator and exactly 32 cycles.

For counts at write 1 uniformly distributed over period P on an STE,
the five-write miss rate is the four-write rate divided by P / 2.
Hatari uses the tone model above and adds a 4-cycle wait per chip
write instruction. Both assumptions remain unverified on a real STE.

## The figures

Figures 1 to 5, 7 and 10 use the tone counter model. Figure 6 uses
the 3.9.4 margin rule. Figure 8 compares RhYMe and Hatari 2.6.1
recordings. Figure 9 uses Hatari traces of both YMXR 0.21.0 tunes.
