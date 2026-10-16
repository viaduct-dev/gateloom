package com.example.sync

import com.pulumi.automation.LocalWorkspace
import com.pulumi.automation.LocalWorkspaceOptions
import com.pulumi.automation.OperationType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** Opt-in real CLI smoke test: no Google provider, credentials, network, or shared state. */
@EnabledIfEnvironmentVariable(named = "GATELOOM_TEST_PULUMI_SIMULATION", matches = "true")
class GoogleGroupSimulationPulumiTest {
    @TempDir lateinit var directory: Path

    @Test
    fun `real Pulumi previews do not mutate state and applies persist simulated membership`() {
        val state = Files.createDirectories(directory.resolve("state"))
        val options = LocalWorkspaceOptions.builder().environmentVariables(mapOf(
            "PULUMI_BACKEND_URL" to state.toUri().toString(),
            "PULUMI_HOME" to directory.resolve("pulumi-home").toString(),
            "PULUMI_CONFIG_PASSPHRASE" to "",
            "PULUMI_SKIP_UPDATE_CHECK" to "true",
        )).build()
        var desired = setOf("alice@gateloom.test", "owner@gateloom.test", "unmanaged@gateloom.test")
        var previous = emptyMap<String, String>()
        LocalWorkspace.createOrSelectStack(GoogleGroupSimulation.PROJECT, "smoke-test",
            { ctx -> GoogleGroupSimulation.stackProgram(desired) { previous }(ctx) }, options).use { stack ->
            try {
                stack.preview()
                assertTrue(GoogleGroupSimulation.managedMemberships(stack.exportStack().deployment()).isEmpty())
                val outputs = stack.up().outputs()
                assertEquals("alice@gateloom.test", outputs.getValue("managedMemberships").value())
                val organizationMembers = "owner@gateloom.test (OWNER), unmanaged@gateloom.test (MEMBER)"
                assertEquals(organizationMembers, outputs.getValue("organizationMemberships").value())
                previous = GoogleGroupSimulation.managedMemberships(stack.exportStack().deployment())
                assertEquals(setOf("alice@gateloom.test"), previous.keys)
                val second = stack.preview().changeSummary()
                assertTrue(second.entries.none { it.key != OperationType.SAME && it.value > 0 }, second.toString())
                desired = emptySet()
                stack.preview()
                assertEquals(previous, GoogleGroupSimulation.managedMemberships(stack.exportStack().deployment()))
                stack.up()
                assertTrue(GoogleGroupSimulation.managedMemberships(stack.exportStack().deployment()).isEmpty())
                assertEquals(organizationMembers, stack.getOutputs().getValue("organizationMemberships").value())
            } finally {
                stack.destroy()
                stack.workspace().removeStack(stack.name())
            }
        }
    }
}
