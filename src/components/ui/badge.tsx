import * as React from "react";
import { cva, type VariantProps } from "class-variance-authority";

import { cn } from "@/lib/utils";

export const badgeVariants = cva(
    "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-xl text-sm font-medium transition-colors",
    {
        variants: {
            variant: {
                default:
                    "bg-blue-500/10 text-blue-100",

                success:
                    "text-emerald-500 font-semibold",

                warning:
                    "text-amber-400/100 font-semibold",

                destructive:
                    "text-[#dc322f] font-semibold",

                info:
                    "text-[#268bd2] font-semibold",

                admin:
                    "rounded-xl border border-[#6c71c4] bg-[#6c71c4]/15 text-purple-400 font-semibold relative overflow-hidden before:absolute before:inset-0 before:-translate-x-full before:bg-[linear-gradient(120deg,transparent_35%,rgba(255,255,255,0.35)_50%,transparent_65%)] hover:before:translate-x-full before:transition-transform before:duration-700",

                github:
                    "border-zinc-700 bg-slate-800 text-slate-400 font-semibold rounded-3xl transition-colors hover:border-slate-400 hover:bg-slate-800/60",

                discord:
                    "border-[#5865F2] bg-slate-800 text-slate-400 font-semibold rounded-3xl hover:border-slate-400 hover:bg-slate-800/60",

                google:
                    "border-zinc-700 bg-slate-800 text-slate-400 font-semibold rounded-3xl hover:border-slate-400 hover:bg-slate-800/60",

                active:
                    "border border-emerald-400/40 bg-emerald-500/15 font-semibold text-emerald-300",

                pending:
                    "border border-amber-400/40 bg-amber-500/15 font-semibold text-amber-200",

                syncing:
                    "border border-blue-400/40 bg-blue-500/15 font-semibold text-blue-300 animate-pulse",

                failed:
                    "border border-red-400/40 bg-red-500/15 font-semibold text-red-500",

                archived:
                    "border border-slate-600 bg-slate-800 font-semibold text-slate-300",

                beta:
                    "border-fuchsia-500/40 bg-fuchsia-500/15 font-semibold text-fuchsia-100",

                preview:
                    "border-purple-500/40 bg-purple-500/15 font-semibold text-purple-100",

                experimental:
                    "border-orange-500/40 bg-orange-500/15 font-semibold text-orange-100",

                new:
                    "border-lime-500/40 bg-lime-500/15 font-semibold text-lime-100",
            },

            size: {
                default: "h-9 px-4",
                sm: "h-7 px-3 text-xs",
                lg: "h-10 px-5",
            },
        },

        defaultVariants: {
            variant: "default",
            size: "default",
        },
    }
);

export interface BadgeProps
    extends React.HTMLAttributes<HTMLSpanElement>,
    VariantProps<typeof badgeVariants> { }

export function Badge({
    className,
    variant,
    size,
    ...props
}: BadgeProps) {
    return (
        <span
            className={cn(badgeVariants({ variant, size, className }))}
            {...props}
        />
    );
}
