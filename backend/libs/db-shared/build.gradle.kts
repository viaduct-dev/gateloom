plugins {
    alias(libs.plugins.kotlinJvm)
    kotlin("plugin.serialization") version "2.1.0"
}

dependencies {
    implementation(platform("io.github.jan-tennert.supabase:bom:3.2.5"))
    implementation("io.github.jan-tennert.supabase:postgrest-kt")
    implementation("io.github.jan-tennert.supabase:auth-kt")
    implementation(libs.ktor.client.cio)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Jakarta Mail for SMTP email sending (SmtpMailer, used by AuthenticatedSupabaseClient's
    // magic-link flow and by ApproveOnboardingRequestResolver in tenants:db).
    implementation("org.eclipse.angus:angus-mail:2.0.3")
}
