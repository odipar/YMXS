// Runs ymxs.wasm, in a page or under Node (doc/tools.md 13). This file has
// the WASI functions that the module imports: the arguments, the standard
// streams, the clocks and random bytes. The streams are buffers in memory.
// The tools open no files, so there is no file system.

const SUCCESS = 0;
const BADF = 8;
const IO = 29;
const CHARACTER_DEVICE = 2;

/** Thrown where a tool calls proc_exit, to end the run with its exit code. */
class Exit {
  constructor(code) {
    this.code = code;
  }
}

function concat(chunks) {
  const out = new Uint8Array(chunks.reduce((sum, chunk) => sum + chunk.length, 0));
  let at = 0;
  for (const chunk of chunks) {
    out.set(chunk, at);
    at += chunk.length;
  }
  return out;
}

/**
 * Runs one tool.
 *
 * @param module a WebAssembly.Module of ymxs.wasm
 * @param tool the name of the tool, such as ymxs-check
 * @param flags the arguments of the tool
 * @param input the bytes of standard input, or a function that returns them.
 *     The first read calls it, and fails if the function throws.
 * @param onReport called with each piece of standard error as it is written
 * @returns a Promise of { exitCode, output, report }, the last two as bytes
 */
export async function run(module, tool, flags, input, onReport) {
  const args = ["ymxs", tool, ...flags].map((arg) => new TextEncoder().encode(arg + "\0"));
  const output = [];
  const report = [];
  let read = 0;
  let memory;
  // The memory can grow during a run, and an old view is then invalid, so
  // each use makes a new one.
  const view = () => new DataView(memory.buffer);
  const bytes = (at, length) => new Uint8Array(memory.buffer, at, length);
  const standard = (fd) => (fd <= 2 ? SUCCESS : BADF);

  /** The [address, length] of each buffer in a list. */
  const buffers = (list, count) => Array.from({ length: count }, (_, i) =>
    [view().getUint32(list + 8 * i, true), view().getUint32(list + 8 * i + 4, true)]);

  const wasi = {
    args_sizes_get(count, size) {
      view().setUint32(count, args.length, true);
      view().setUint32(size, args.reduce((sum, arg) => sum + arg.length, 0), true);
      return SUCCESS;
    },
    args_get(list, at) {
      for (const [i, arg] of args.entries()) {
        view().setUint32(list + 4 * i, at, true);
        bytes(at, arg.length).set(arg);
        at += arg.length;
      }
      return SUCCESS;
    },
    environ_sizes_get(count, size) {
      view().setUint32(count, 0, true);
      view().setUint32(size, 0, true);
      return SUCCESS;
    },
    environ_get: () => SUCCESS,
    clock_time_get(clock, precision, at) {
      // clock 0 is the time of day, and the others count from an arbitrary
      // time
      const now = clock === 0 ? Date.now() : performance.now();
      view().setBigUint64(at, BigInt(Math.round(now * 1e6)), true);
      return SUCCESS;
    },
    random_get(at, length) {
      // getRandomValues fills at most 65,536 bytes
      for (let done = 0; done < length; done += 65536) {
        crypto.getRandomValues(bytes(at + done, Math.min(length - done, 65536)));
      }
      return SUCCESS;
    },
    sched_yield: () => SUCCESS,
    proc_exit(code) {
      throw new Exit(code);
    },
    fd_read(fd, list, count, total) {
      if (fd !== 0) {
        return BADF;
      }
      if (typeof input === "function") {
        try {
          input = input();
        } catch {
          return IO;
        }
      }
      const from = read;
      for (const [at, length] of buffers(list, count)) {
        const chunk = input.subarray(read, read + length);
        bytes(at, chunk.length).set(chunk);
        read += chunk.length;
      }
      view().setUint32(total, read - from, true);
      return SUCCESS;
    },
    fd_write(fd, list, count, total) {
      if (fd !== 1 && fd !== 2) {
        return BADF;
      }
      let written = 0;
      for (const [at, length] of buffers(list, count)) {
        const chunk = bytes(at, length).slice();
        (fd === 1 ? output : report).push(chunk);
        if (fd === 2) {
          onReport?.(chunk);
        }
        written += length;
      }
      view().setUint32(total, written, true);
      return SUCCESS;
    },
    fd_close: standard,
    fd_fdstat_get(fd, at) {
      if (standard(fd) !== SUCCESS) {
        return BADF;
      }
      bytes(at, 24).fill(0);
      view().setUint8(at, CHARACTER_DEVICE);
      // all rights
      bytes(at + 8, 16).fill(0xff);
      return SUCCESS;
    },
    fd_fdstat_set_flags: standard,
    fd_prestat_get: () => BADF,
    fd_prestat_dir_name: () => BADF,
    poll_oneoff(subscriptions, events, count, total) {
      // A stream is always ready, and a clock at its time. A run has only one
      // thread, so this waits in a loop.
      for (let i = 0; i < count; i++) {
        const at = subscriptions + 48 * i;
        const kind = view().getUint8(at + 8);
        if (kind === 0) {
          const clock = view().getUint32(at + 16, true) === 0 ? Date : performance;
          const timeout = Number(view().getBigUint64(at + 24, true)) / 1e6;
          const absolute = (view().getUint16(at + 40, true) & 1) !== 0;
          const until = absolute ? timeout : clock.now() + timeout;
          while (clock.now() < until);
        }
        const event = events + 32 * i;
        bytes(event, 32).fill(0);
        view().setBigUint64(event, view().getBigUint64(at, true), true);
        view().setUint8(event + 10, kind);
        const ready = kind === 1 && typeof input !== "function" ? input.length - read : 0;
        view().setBigUint64(event + 16, BigInt(ready), true);
      }
      view().setUint32(total, count, true);
      return SUCCESS;
    },
  };

  const instance = await WebAssembly.instantiate(module, { wasi_snapshot_preview1: wasi });
  memory = instance.exports.memory;
  let exitCode = 0;
  try {
    instance.exports._start();
  } catch (thrown) {
    if (!(thrown instanceof Exit)) {
      throw thrown;
    }
    exitCode = thrown.code;
  }
  return { exitCode, output: concat(output), report: concat(report) };
}

/**
 * Runs one tool as {@link run} does, with the report as text. onReport is
 * called with each line of it.
 */
export async function runLines(module, tool, flags, input, onReport) {
  const decoder = new TextDecoder();
  let pending = "";
  const result = await run(module, tool, flags, input, (chunk) => {
    const lines = (pending + decoder.decode(chunk, { stream: true })).split("\n");
    pending = lines.pop();
    lines.forEach((line) => onReport?.(line));
  });
  if (pending !== "") {
    onReport?.(pending);
  }
  return { ...result, report: new TextDecoder().decode(result.report) };
}
