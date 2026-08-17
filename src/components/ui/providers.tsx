// components/ProviderIcon.tsx

import { SiGithub, SiDiscord, SiGoogle } from "react-icons/si";

type Provider = "github" | "discord" | "google";

export function ProviderIcon({
  provider,
  className = "h-4 w-4",
}: {
  provider: Provider;
  className?: string;
}) {
  switch (provider) {
    case "github":
      return <SiGithub className="text-slate-400" />;

    case "discord":
      return <SiDiscord className="text-slate-400" />;

    case "google":
      return <SiGoogle className="text-slate-400" />;
  }
}
