// The five YMXS tools as a library, for a web page and for Node (doc/tools.md
// 13).
//
//   import { run } from "./ymxs/ymxs.js";
//   const { exitCode, output, report } = await run("ymxs-json-to-csv", [], json);
//
// ymxs.wasm must be in the directory of this file. In a page the tools run in
// a Web Worker, and under Node in the thread of the caller.

import { runLines } from "./ymxs-wasi.js";

const wasm = new URL("./ymxs.wasm", import.meta.url);

let compiled;
let worker;
let last = Promise.resolve();

const aborted = () => new DOMException("The run was stopped", "AbortError");

async function runHere(tool, flags, input, onReport) {
  if (!compiled) {
    const { readFile } = await import("node:fs/promises");
    compiled = await WebAssembly.compile(await readFile(wasm));
  }
  return runLines(compiled, tool, flags, input, onReport);
}

function runInWorker(tool, flags, input, onReport, signal) {
  return new Promise((resolve, reject) => {
    worker ??= new Worker(new URL("./ymxs-worker.js", import.meta.url), { type: "module" });
    const at = worker;
    const end = (settle, value) => {
      at.onmessage = null;
      at.onerror = null;
      signal?.removeEventListener("abort", stop);
      settle(value);
    };
    // Drops a worker that failed. The next run starts another one.
    const drop = (error) => {
      at.terminate();
      worker = undefined;
      end(reject, error);
    };
    const stop = () => drop(aborted());
    at.onmessage = ({ data }) => {
      if (data.line !== undefined) {
        onReport?.(data.line);
      } else if (data.error !== undefined) {
        end(reject, new Error(data.error));
      } else {
        end(resolve, data.result);
      }
    };
    at.onerror = (event) => drop(new Error(event.message ?? "The worker did not start"));
    at.postMessage({ wasm: wasm.href, tool, flags, input });
    signal?.addEventListener("abort", stop, { once: true });
  });
}

/**
 * Runs a tool. Runs come one at a time, in the order of the calls.
 *
 * @param tool ym-to-ymxs, ymxs-check, ymxs-json-to-csv, ymxs-csv-to-json or
 *     ymxs-merge
 * @param flags the arguments of the tool
 * @param input standard input: a string, a Uint8Array, an ArrayBuffer or an
 *     array of byte values. The call copies it, so the caller can change it
 *     before the run starts.
 * @param options onReport is called with each line of standard error as the
 *     tool writes it. signal is an AbortSignal: the Promise rejects with an
 *     AbortError. In a page it stops the run in progress, and under Node only
 *     a run that has not started.
 * @returns a Promise of { exitCode, output, report }. exitCode is 0 for an
 *     output, 1 for an error in the input and 2 for a wrong call. output is
 *     the bytes of standard output, and report the text of standard error.
 */
export function run(tool, flags = [], input = "", { onReport, signal } = {}) {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input)
    : new Uint8Array(input).slice();
  const args = Array.from(flags, String);
  const one = async () => {
    if (signal?.aborted) {
      throw aborted();
    }
    return typeof Worker === "undefined" ? runHere(tool, args, bytes, onReport)
      : runInWorker(tool, args, bytes, onReport, signal);
  };
  const result = last.then(one);
  last = result.catch(() => {});
  return result;
}
