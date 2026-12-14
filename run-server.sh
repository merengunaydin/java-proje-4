#!/usr/bin/env sh
# Starts the Campus Food Sharing server (default port 5555).
# Usage: ./run-server.sh [--port 5555] [--db campusfood.db] [--staff-code STAFF-2026]
cd "$(dirname "$0")"
[ -f target/campus-food.jar ] || ./mvnw -q package -DskipTests || exit 1
exec java -jar target/campus-food.jar server "$@"
