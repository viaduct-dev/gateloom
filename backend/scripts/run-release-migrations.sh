#!/bin/sh
# Run only from the release job, after a successful image build.
set -eu
: "${DATABASE_URL:?DATABASE_URL is required for release migrations}"
exec java -cp '/app/lib/*' com.example.FlywayMigrateKt
