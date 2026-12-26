// The same calls the PC app makes, answered by Android instead of Tauri.
const pending = new Map<number, [(v: any) => void, (e: unknown) => void]>();
const listeners = new Map<string, Set<(e: { payload: any }) => void>>();
let last = 0;
(window as any).__reply = (id: number, ok: boolean, value: unknown) => {
  pending.get(id)?.[ok ? 0 : 1](value);
  pending.delete(id);
};
(window as any).__emit = (name: string, payload: unknown) => listeners.get(name)?.forEach(f => f({ payload }));
export const invoke = <T = unknown>(command: string, args: object = {}) =>
  new Promise<T>((resolve, reject) => {
    pending.set(++last, [resolve, reject]);
    (window as any).Android.invoke(last, command, JSON.stringify(args));
  });
export async function listen<T>(name: string, handler: (e: { payload: T }) => void) {
  const set = listeners.get(name) ?? new Set();
  listeners.set(name, set.add(handler));
  return () => { set.delete(handler); };
}
export const getVersion = async () => "1.0 (Android)";
