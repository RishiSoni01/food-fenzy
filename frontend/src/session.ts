import { QueryClient } from "@tanstack/react-query";
import type { User } from "./api";

export const client = new QueryClient({
  defaultOptions: { queries: { retry: false, staleTime: 15000 } },
});
let generation = 0;
const pending = new Set<AbortController>();
export const sessionGeneration = () => generation;
export function sessionKey(...parts: unknown[]) {
  return [
    "private",
    client.getQueryData<User | null>(["me"])?.id ?? "guest",
    generation,
    ...parts,
  ];
}
export function sessionRequest() {
  const controller = new AbortController();
  const started = generation;
  pending.add(controller);
  return {
    signal: controller.signal,
    current: () => started === generation,
    done: () => pending.delete(controller),
  };
}
export function replaceSession(user: User | null) {
  generation++;
  for (const request of pending) request.abort();
  pending.clear();
  // Keep the identity query's observer attached: clearing the entire client would
  // orphan the mounted App observer and leave its old user visible after logout.
  void client.cancelQueries();
  client.removeQueries({ predicate: (query) => query.queryKey[0] !== "me" });
  client.getMutationCache().clear();
  client.setQueryData(["me"], user);
}
export function expireSession() {
  if (client.getQueryData(["me"])) replaceSession(null);
}
