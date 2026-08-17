import { createContext, useContext } from "react";
import type { Dispatch, SetStateAction } from "react";

export type ShellHeaderAction = {
  label: string;
  onClick: () => void;
  disabled?: boolean;
  className?: string;
};

export const ShellHeaderActionContext = createContext<Dispatch<SetStateAction<ShellHeaderAction | null>> | null>(null);

export function useShellHeaderAction() {
  return useContext(ShellHeaderActionContext);
}
