import { useState } from "react";

import { Button } from "@/components/ui/button";
import {
    Card,
    CardContent,
    CardHeader,
    CardTitle,
    CardDescription,
} from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import {
    Alert,
    AlertTitle,
    AlertDescription,
} from "@/components/ui/alert";

import {
    AlertDialog,
    AlertDialogAction,
    AlertDialogCancel,
    AlertDialogContent,
    AlertDialogDescription,
    AlertDialogFooter,
    AlertDialogHeader,
    AlertDialogTitle,
    AlertDialogTrigger,
} from "@/components/ui/alert-dialog";

import {
    Tooltip,
    TooltipContent,
    TooltipProvider,
    TooltipTrigger,
} from "@/components/ui/tooltip";

import { AdminPanel } from "@/components/AdminPanel";
import MyGroupsMenu from "@/components/MyGroupsMenu";
import { UserList } from "@/components/UserList";
import OnboardingModal from "@/components/OnboardingModal";
import { Badge } from "@/components/ui/badge";
import { ProviderIcon } from "@/components/ui/providers";

import {
    Shield,
    CheckCircle2,
    AlertTriangle,
    XCircle,
    Info,
    Zap,
    Clock3,
    RefreshCw,
    Archive,
    FlaskConical,
    Sparkles,
    Eye,
    BadgePlus,
} from "lucide-react";

export default function DesignTest() {
    const [openOnboarding, setOpenOnboarding] = useState(false);

    return (
        <div className="mx-auto max-w-7xl space-y-8">
            {/* Header */}

            <section className="rounded-2xl border border-teal-950/20 bg-slate-900 p-8 shadow-xl backdrop-blur">
                <h1 className="text-4xl font-bold tracking-tight text-white">
                    Design Test
                </h1>

                <p className="mt-3 max-w-3xl text-lg text-slate-300">
                    Central sandbox for testing every reusable UI component in Gateloom.
                    This page should stay consistent with the Dashboard styling so new
                    components can be evaluated in-context.
                </p>
            </section>

            {/* Basic Components */}

            <div className="grid gap-8 xl:grid-cols-2">
                <Card className="rounded-2xl border border-teal-950/20 bg-slate-900 shadow-inner">
                    <CardHeader>
                        <CardTitle className="text-white">Buttons</CardTitle>

                        <CardDescription className="text-slate-400">
                            Test all button variants.
                        </CardDescription>
                    </CardHeader>

                    <CardContent className="flex flex-wrap gap-4">
                        <Button>Default</Button>

                        <Button variant="secondary">Secondary</Button>

                        <Button variant="outline">Outline</Button>

                        <Button variant="destructive">Delete</Button>

                        <Button variant="ghost">Ghost</Button>

                        <Button variant="link">Link</Button>
                    </CardContent>
                </Card>

                <Card className="rounded-2xl border border-teal-950/20 bg-slate-900 shadow-xl">
                    <CardHeader>
                        <CardTitle className="text-white">Inputs</CardTitle>

                        <CardDescription className="text-slate-400">
                            Standard form controls.
                        </CardDescription>
                    </CardHeader>

                    <CardContent className="space-y-4">
                        <Input placeholder="Enter text..." />

                        <Input placeholder="Disabled input" disabled />
                    </CardContent>
                </Card>
            </div>

            {/* Alerts */}

            <Card className="rounded-2xl rounded-2xl border border-teal-950/20 bg-slate-900 shadow-xl">
                <CardHeader>
                    <CardTitle className="text-white">Alerts</CardTitle>

                    <CardDescription className="text-slate-400">
                        Notification and messaging styles.
                    </CardDescription>
                </CardHeader>

                <CardContent>
                    <Alert className="border-yellow-700 bg-yellow-950/40">
                        <AlertTitle className="text-yellow-200">
                            🚨 Information
                        </AlertTitle>

                        <AlertDescription className="text-slate-300">
                            This is the standard alert component.
                        </AlertDescription>
                    </Alert>
                </CardContent>
            </Card>

            {/* Tooltip + Dialog */}

            <div className="grid gap-8 xl:grid-cols-2">
                <Card className="rounded-2xl rounded-2xl border border-teal-950/20 bg-slate-900 shadow-xl">
                    <CardHeader>
                        <CardTitle className="text-white">Tooltip</CardTitle>

                        <CardDescription className="text-slate-400">
                            Hover interactions.
                        </CardDescription>
                    </CardHeader>

                    <CardContent>
                        <TooltipProvider>
                            <Tooltip>
                                <TooltipTrigger asChild>
                                    <Button>Hover Me</Button>
                                </TooltipTrigger>

                                <TooltipContent>
                                    Tooltip component works.
                                </TooltipContent>
                            </Tooltip>
                        </TooltipProvider>
                    </CardContent>
                </Card>

                <Card className="rounded-2xl rounded-2xl border border-teal-950/20 bg-slate-900 shadow-xl">
                    <CardHeader>
                        <CardTitle className="text-white">Alert Dialog</CardTitle>

                        <CardDescription className="text-slate-400">
                            Confirmation dialogs.
                        </CardDescription>
                    </CardHeader>

                    <CardContent>
                        <AlertDialog>
                            <AlertDialogTrigger asChild>
                                <Button>Open Dialog</Button>
                            </AlertDialogTrigger>

                            <AlertDialogContent className="border-slate-800 bg-slate-900">
                                <AlertDialogHeader>
                                    <AlertDialogTitle>
                                        Confirm Action
                                    </AlertDialogTitle>

                                    <AlertDialogDescription>
                                        This is the AlertDialog component.
                                    </AlertDialogDescription>
                                </AlertDialogHeader>

                                <AlertDialogFooter>
                                    <AlertDialogCancel>
                                        Cancel
                                    </AlertDialogCancel>

                                    <AlertDialogAction>
                                        Continue
                                    </AlertDialogAction>
                                </AlertDialogFooter>
                            </AlertDialogContent>
                        </AlertDialog>
                    </CardContent>
                </Card>
            </div>

            {/* Larger Components */}

            <Card className="rounded-2xl border border-teal-950/20 bg-slate-900 shadow-inner">
                <CardHeader>
                    <CardTitle className="text-white">
                        Badges
                    </CardTitle>

                    <CardDescription className="text-slate-400">
                        Test all badge variants.
                    </CardDescription>
                </CardHeader>

                <CardContent className="flex flex-wrap gap-4">
                    <CardContent className="flex flex-wrap gap-4">
                        <Badge variant="success">
                            <CheckCircle2 className="h-3.5 w-3.5 text-green-500" />
                            Success
                        </Badge>

                        <Badge variant="warning">
                            <AlertTriangle className="h-3.5 w-3.5 text-yellow-500" />
                            Warning
                        </Badge>

                        <Badge variant="destructive">
                            <XCircle className="h-3.5 w-3.5 text-red-500" />
                            Danger
                        </Badge>

                        <Tooltip>
                            <TooltipTrigger asChild>
                                <span className="inline-flex cursor-help">
                                    <Badge variant="info">
                                        <Info className="h-3.5 w-3.5 text-cyan-500" />
                                        Info
                                    </Badge>
                                </span>
                            </TooltipTrigger>

                            <TooltipContent side="top">
                                Tooltip component works.
                            </TooltipContent>
                        </Tooltip>

                        <Badge variant="admin">
                            <Shield className="h-3.5 w-3.5 text-purple-400" />
                            Admin
                        </Badge>

                        <a
                            href="https://github.com/login"
                            target="_blank"
                            rel="noopener noreferrer"
                        >
                            <Badge variant="github">
                                <ProviderIcon provider="github" />
                                GitHub
                            </Badge>
                        </a>

                        <a
                            href="https://discord.com/login"
                            target="_blank"
                            rel="noopener noreferrer"
                        >
                            <Badge variant="discord" className="group">
                                <ProviderIcon provider="discord" />
                                Discord
                            </Badge>
                        </a>

                        <a
                            href="https://accounts.google.com/signin"
                            target="_blank"
                            rel="noopener noreferrer"
                        >
                            <Badge variant="google">
                                <ProviderIcon provider="google" />
                                Google
                            </Badge>
                        </a>

                        <Badge variant="active">
                            <Zap className="h-3.5 w-3.5" />
                            Active
                        </Badge>

                        <Badge variant="pending">
                            <Clock3 className="h-3.5 w-3.5" />
                            Pending
                        </Badge>

                        <Badge variant="syncing">
                            <RefreshCw className="h-3.5 w-3.5 animate-spin" />
                            Syncing
                        </Badge>

                        <Badge variant="failed">
                            <XCircle className="h-3.5 w-3.5" />
                            Failed
                        </Badge>

                        <Badge variant="archived">
                            <Archive className="h-3.5 w-3.5" />
                            Archived
                        </Badge>

                        <Badge variant="preview">
                            <Eye className="h-3.5 w-3.5" />
                            Preview
                        </Badge>

                        <Badge variant="experimental">
                            <FlaskConical className="h-3.5 w-3.5" />
                            Experimental
                        </Badge>

                        <Badge variant="new">
                            <Sparkles className="h-3.5 w-3.5" />
                            New
                        </Badge>
                    </CardContent>
                </CardContent>
            </Card>

            <Card className="rounded-2xl rounded-2xl border border-slate-950/20 bg-slate-900 shadow-xl">
                <CardHeader>
                    <CardTitle className="text-white">
                        Onboarding Modal
                    </CardTitle>

                    <CardDescription className="text-slate-400">
                        Launch the onboarding workflow.
                    </CardDescription>
                </CardHeader>

                <CardContent>
                    <Button onClick={() => setOpenOnboarding(true)}>
                        Open Onboarding Modal
                    </Button>

                    <OnboardingModal
                        open={openOnboarding}
                        onClose={() => setOpenOnboarding(false)}
                    />
                </CardContent>
            </Card>
        </div>
    );
}
