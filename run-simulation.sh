#!/usr/bin/env sh
# N clients reserve the same food at the same moment (server must be running).
# Usage: ./run-simulation.sh [--clients 50] [--portions 20] [--host localhost] [--port 5555]
cd "$(dirname "$0")"
[ -f target/campus-food.jar ] || ./mvnw -q package -DskipTests || exit 1
exec java -jar target/campus-food.jar simulate "$@"
