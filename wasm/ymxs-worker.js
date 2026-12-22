// The Web Worker in which ymxs.js runs the tools, so that the page still
// responds during a run (doc/tools.md 13). Each message to it is a run. It
// answers with a message for each line of standard error, and at the end one
// with the result or the error.

import { runLines } from "./ymxs-wasi.js";

let compiled;

async function compile(url) {
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`${url}: ${response.status} ${response.statusText}`);
  }
  return WebAssembly.compile(await response.arrayBuffer());
}

self.onmessage = async ({ data: { wasm, tool, flags, input } }) => {
  try {
    compiled ??= await compile(wasm);
    const result = await runLines(compiled, tool, flags, input,
      (line) => self.postMessage({ line }));
    self.postMessage({ result }, [result.output.buffer]);
  } catch (thrown) {
    self.postMessage({ error: String(thrown) });
  }
};
