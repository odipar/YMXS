package ymxs

import "fmt"

// The figures of the YM2149 and the MC68901.

// Clock is the clock of the MC68901 timers, in Hz.
const Clock = 2457600

// MostCount is the largest count of a timer. Its data register is a byte, and
// 0 is a count too.
const MostCount = 255

// ZeroCounts is the clock steps of a count of 0: 256, since a timer counts
// down through zero.
const ZeroCounts = 256

// Ticks returns the clock steps of a count: ZeroCounts for 0, and otherwise
// the count itself.
func Ticks(count int) int {
	if count == 0 {
		return ZeroCounts
	}
	return count
}

// CpuClock is the clock of the 68000 in an Atari ST, in Hz, rounded.
const CpuClock = 8_000_000

// TickCycles is the cycles to enter an interrupt and to leave it, 44 and 20
// in the manual. The code of the handler comes on top.
const TickCycles = 64

// MostTicks is the number of ticks a second at which the 68000 only enters
// and leaves interrupts, and has no cycle left for a handler or the frame.
// The real limit of a player is lower, and is measured with that player.
const MostTicks = CpuClock / TickCycles

// Most returns the largest value of the register. The smallest is 0.
//
//   - A tone period and the envelope period are in two registers, one with the
//     low bits and one with the high bits.
//   - A volume has 5 bits: 4 for the level, and 1 that selects the envelope
//     generator.
//   - R7 has 6 bits. Its bits 7 and 6 are the directions of the I/O ports,
//     which belong to the host.
func Most(register Register) int {
	switch register {
	case R0, R2, R4, R11, R12:
		return 255
	case R1, R3, R5, R13:
		return 15
	case R6, R8, R9, R10:
		return 31
	case R7:
		return 63
	}
	panic(fmt.Sprintf("no register %d", int(register)))
}

// Reaches returns the range of the register, as text for a message.
func Reaches(register Register) string {
	switch register {
	case R0, R1:
		return "voice A's tone period"
	case R2, R3:
		return "voice B's tone period"
	case R4, R5:
		return "voice C's tone period"
	case R6:
		return "the noise period"
	case R7:
		return "mixing"
	case R8:
		return "voice A's volume"
	case R9:
		return "voice B's volume"
	case R10:
		return "voice C's volume"
	case R11, R12:
		return "the envelope period"
	case R13:
		return "the envelope shape"
	}
	panic(fmt.Sprintf("no register %d", int(register)))
}

// Fine returns the register with the low bits of a tone period: R0, R2 or R4.
func Fine(voice Voice) Register {
	return Register(2 * int(voice))
}

// Coarse returns the register with the high bits of a tone period: R1, R3 or
// R5.
func Coarse(voice Voice) Register {
	return Register(2*int(voice) + 1)
}

// Volume returns the volume register of a voice: R8, R9 or R10.
func Volume(voice Voice) Register {
	return Register(8 + int(voice))
}

// Number returns the number of a register, 0 to 13.
func Number(register Register) int {
	return int(register)
}

// RegisterAt returns the register with number at, or an error where a tune
// has no such register.
func RegisterAt(at int) (Register, error) {
	if at < 0 || at >= len(Registers) {
		return 0, fmt.Errorf("no register %d: a tune reaches R0 to R13", at)
	}
	return Registers[at], nil
}

// Divides returns the number that the prescaler divides the clock by.
func Divides(prescaler Prescaler) int {
	switch prescaler {
	case By4:
		return 4
	case By10:
		return 10
	case By16:
		return 16
	case By50:
		return 50
	case By64:
		return 64
	case By100:
		return 100
	case By200:
		return 200
	}
	panic(fmt.Sprintf("no prescaler %d", int(prescaler)))
}

// PrescalerBy returns the prescaler that divides by that number, or an error
// where the chip has none.
func PrescalerBy(by int) (Prescaler, error) {
	for _, one := range Prescalers {
		if Divides(one) == by {
			return one, nil
		}
	}
	return 0, fmt.Errorf("no prescaler divides by %d: a timer's are 4, 10, 16, 50,"+
		" 64, 100 and 200", by)
}

// Rate returns the rate of a timer, in ticks a second.
func Rate(prescaler Prescaler, count int) int {
	return Clock / (Divides(prescaler) * Ticks(count))
}

// mostFrames is the largest estimate of Frames.
const mostFrames = 1 << 30

// Frames returns the number of frames that a source of that many rows plays,
// in a tune of called frames a second. It is rounded up, with a sixteenth of
// a frame added because the start comes some time after the beginning of its
// frame.
//
// This is an estimate. A tune has the row on which a source starts, but not
// the one on which it ends, so a warning that depends on this figure is
// reported as an estimate too.
//
// An estimate above mostFrames is that number, which is past the last row of
// every tune, so that the product fits in 64 bits.
func Frames(rows int, prescaler Prescaler, count, called int) int {
	row := int64(Divides(prescaler)) * int64(Ticks(count)) * int64(called)
	if int64(rows) > mostFrames*Clock/row {
		return mostFrames
	}
	scaled := int64(rows)*row + Clock/16
	return int(min(mostFrames, (scaled+Clock-1)/Clock))
}
