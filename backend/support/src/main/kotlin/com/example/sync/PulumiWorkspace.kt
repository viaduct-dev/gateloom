package com.example.sync

import com.pulumi.automation.LocalWorkspaceOptions

/** Shared Pulumi backend configuration; providers do not depend on another tenant. */
fun pulumiWorkspaceOptions(): LocalWorkspaceOptions = LocalWorkspaceOptions.builder()
    .environmentVariables(mapOf(
        "PULUMI_BACKEND_URL" to (System.getenv("PULUMI_BACKEND_URL") ?: "file://~"),
        "PULUMI_CONFIG_PASSPHRASE" to (System.getenv("PULUMI_CONFIG_PASSPHRASE") ?: ""),
    ))
    .build()
