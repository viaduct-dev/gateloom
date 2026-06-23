import React from "react";
import { registerPlugin } from "@/lib/plugin-registry";

registerPlugin({
  id: "buffer",
  navItems: [{ label: "Social", to: "/social" }],
  routes: [
    {
      path: "/social",
      component: React.lazy(() => import("./pages/SocialPosts")),
    },
  ],
});
