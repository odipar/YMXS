//go:build unix

package tool

import (
	"os/signal"
	"syscall"
)

// A write to a closed pipe returns an error, so that the tool reports it and
// exits with 2 (doc/tools.md 3.5). Without this the signal SIGPIPE ends the
// program.
func init() {
	signal.Ignore(syscall.SIGPIPE)
}
