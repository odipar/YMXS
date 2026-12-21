// The five YMXS tools as a library, for a web page and for Node
// (doc/tools.md 13). A call runs a tool once, as its executable does: flags
// and standard input in, standard output, standard error and the exit code
// out.
//
//   import { run } from "./ymxs/ymxs.js";
//   const { exitCode, output, report } = await run("ymxs-json-to-csv", [], json);
//
// ymxs.wasm is read from the directory of this file. In a page the tools run
// in a Web Worker, and under Node in the thread of the caller.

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
    // The next run starts another worker.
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
 * Runs a tool once. Calls run one at a time, in the order they are made.
 *
 * @param tool ym-to-ymxs, ymxs-check, ymxs-json-to-csv, ymxs-csv-to-json or
 *     ymxs-merge
 * @param flags the arguments of the tool, as its executable reads them
 * @param input standard input: a string, a Uint8Array, an ArrayBuffer or an
 *     array of byte values
 * @param options onReport, called with each line of standard error as the
 *     tool writes it; signal, an AbortSignal. In a page it stops the run in
 *     progress, and under Node it stops a run that has not started. The
 *     Promise then rejects with an AbortError.
 * @returns a Promise of { exitCode, output, report }: exitCode is 0 for an
 *     output, 1 for an error in the input and 2 for a wrong call, output is
 *     the bytes of standard output and report the text of standard error
 */
export function run(tool, flags = [], input = "", { onReport, signal } = {}) {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input)
    : input instanceof Uint8Array ? input : new Uint8Array(input);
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
