#!/usr/bin/env sh
# Starts a JavaFX client. Run it several times for several clients.
# Usage: ./run-client.sh [--host 192.168.1.20] [--port 5555]   (--host=... also works)
cd "$(dirname "$0")"
[ -f target/campus-food.jar ] || ./mvnw -q package -DskipTests || exit 1
exec java -jar target/campus-food.jar client "$@"
