// The Web Worker ymxs.js runs a tool in (doc/tools.md 13), so the thread of
// the page is free during a run. It compiles ymxs.wasm at the first message
// and runs one tool a message. Each line of standard error is a message as
// the tool writes it, and the last message is the result or the error.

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
