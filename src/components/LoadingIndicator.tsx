import { LoaderCircle } from "lucide-react";
import { cn } from "@/lib/utils";

export default function LoadingIndicator({ message, detail, className }: {
  message: string;
  detail?: string;
  className?: string;
}) {
  return (
    <div role="status" className={cn("flex items-center gap-3 text-slate-300", className)}>
      <LoaderCircle aria-hidden="true" className="h-7 w-7 shrink-0 animate-spin text-blue-400 motion-reduce:animate-none" />
      <div>
        <p className="font-medium">{message}</p>
        {detail && <p className="mt-1 text-sm text-slate-400">{detail}</p>}
      </div>
    </div>
  );
}
