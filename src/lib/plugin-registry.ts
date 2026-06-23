import type React from "react";

export interface NavContext {
  isAdmin: boolean;
  groupNames: string[];
}

export interface NavItem {
  label: string;
  to: string;
  end?: boolean;
  visibleTo?: (ctx: NavContext) => boolean;
}

export interface RouteDefinition {
  path: string;
  component: React.LazyExoticComponent<React.ComponentType>;
}

export interface Plugin {
  id: string;
  navItems: NavItem[];
  routes: RouteDefinition[];
}

const plugins: Plugin[] = [];

export function registerPlugin(plugin: Plugin) {
  plugins.push(plugin);
}

export function getPlugins(): Plugin[] {
  return plugins;
}

export function getNavItems(ctx: NavContext): NavItem[] {
  return plugins
    .flatMap((p) => p.navItems)
    .filter((item) => !item.visibleTo || item.visibleTo(ctx));
}

export function getRoutes(): RouteDefinition[] {
  return plugins.flatMap((p) => p.routes);
}
