import { createContext, useContext } from "react";

export const ShellHeaderActionSlotContext = createContext<HTMLDivElement | null>(null);

export function useShellHeaderActionSlot() {
  return useContext(ShellHeaderActionSlotContext);
}
