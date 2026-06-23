import type React from "react";

export interface NavItem {
  label: string;
  to: string;
  end?: boolean;
}

export interface Plugin {
  id: string;
  navItems: NavItem[];
  routes: RouteDefinition[];
}

export interface RouteDefinition {
  path: string;
  component: React.LazyExoticComponent<React.ComponentType>;
}

const plugins: Plugin[] = [];

export function registerPlugin(plugin: Plugin) {
  plugins.push(plugin);
}

export function getPlugins(): Plugin[] {
  return plugins;
}

export function getNavItems(): NavItem[] {
  return plugins.flatMap((p) => p.navItems);
}

export function getRoutes(): RouteDefinition[] {
  return plugins.flatMap((p) => p.routes);
}
