// SPDX-License-Identifier: GPL-3.0-or-later

const status = document.querySelector<HTMLElement>("#status");
const worker = new Worker(new URL("../../../../src/demon/worker.ts", import.meta.url), {
  type: "module",
  name: "demon-lattaque"
});

worker.addEventListener("message", (event: MessageEvent<unknown>) => {
  if (status) status.textContent = `Worker message: ${JSON.stringify(event.data)}`;
});

worker.addEventListener("error", (event) => {
  if (status) status.textContent = `Worker error: ${event.message}`;
});
