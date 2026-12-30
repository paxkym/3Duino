#!/usr/bin/env bash

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FIRMWARE_DIR="$ROOT/3DS Communicator"
JAVA_DIR="$ROOT/Forward processor/Program/threeduino"

if command -v pio >/dev/null 2>&1; then
  PIO="$(command -v pio)"
elif [ -x "$HOME/.platformio/penv/bin/pio" ]; then
  PIO="$HOME/.platformio/penv/bin/pio"
else
  echo "PlatformIO Core is not installed or is not on PATH." >&2
  exit 1
fi

resolve_serial_port() {
  if [ -n "${SERIAL_PORT:-}" ]; then
    printf '%s\n' "$SERIAL_PORT"
    return
  fi

  local ports
  ports="$(printf '%s\n' /dev/cu.usbmodem* /dev/cu.usbserial* 2>/dev/null | grep -v '\*' || true)"
  if [ -n "$ports" ]; then
    printf '%s\n' "$ports" | head -n 1
  fi
}

usage() {
  cat <<'EOF'
Usage: tools/dev.sh <command> [options]

Firmware:
  firmware-build                 Compile the STM8 firmware
  firmware-upload [PORT]         Upload firmware (auto-detect serial port)
  firmware-upload-monitor [SEC]  Upload, then capture serial output for SEC seconds
  firmware-monitor [SEC]         Capture serial output (default: interactive)

Java:
  java-build                     Compile and run Maven tests
  java-gui [PORT]                Open the cartridge downloader window
  java-run                       Run ThreeDuino
  java-test                      Run Maven tests
  java-test-rom [PORT]           Run the non-interactive ROM block test
  java-crc-probe [PORT]          Print plaintext ROM block and raw/decrypted CRC trailers
  java-read-first-4k [PORT]       Read and print the first 4096 ROM bytes
  java-read-first-8k [PORT]       Read and print the first 8192 ROM bytes
  java-read-rom-block [PORT] [OFFSET]  Read one aligned 512-byte ROM block
  java-info [PORT]               Reset, read live InitialData, and print metadata
  java-read-all [PORT] [OUTPUT]  Reset, inspect, test, and download the full cartridge
EOF
}

case "${1:-}" in
  firmware-build)
    "$PIO" run -d "$FIRMWARE_DIR"
    ;;
  firmware-upload)
    "$PIO" run -d "$FIRMWARE_DIR" -t upload
    ;;
  firmware-monitor)
    port="${SERIAL_PORT:-$(resolve_serial_port)}"
    if [ -z "$port" ]; then
      echo "No ST-LINK serial port found." >&2
      exit 1
    fi
    if [ -n "${2:-}" ]; then
      mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java \
        -Dexec.args="--monitor $port $2"
    else
      mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java \
        -Dexec.args="--monitor $port"
    fi
    ;;
  firmware-upload-monitor)
    "$0" firmware-upload
    "$0" firmware-monitor "${2:-15}"
    ;;
  java-build|java-test)
    mvn -f "$JAVA_DIR/pom.xml" test
    ;;
  java-run)
    port="${2:-$(resolve_serial_port)}"
    if [ -z "$port" ]; then
      echo "No USB serial port found." >&2
      exit 1
    fi
    mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--port $port"
    ;;
  java-gui)
    port="${2:-$(resolve_serial_port)}"
    if [ -n "$port" ]; then
      mvn -q -Pgui -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="$port"
    else
      mvn -q -Pgui -f "$JAVA_DIR/pom.xml" compile exec:java
    fi
    ;;
  java-test-rom)
    port="${2:-$(resolve_serial_port)}"
    if [ -z "$port" ]; then
      echo "No USB serial port found." >&2
      exit 1
    fi
    THREEDUINO_PORT="$port" mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--test-rom"
    ;;
  java-crc-probe)
    port="${2:-$(resolve_serial_port)}"
    [ -n "$port" ] || { echo "No USB serial port found." >&2; exit 1; }
    THREEDUINO_PORT="$port" mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--crc-probe"
    ;;
  java-read-first-4k)
    port="${2:-$(resolve_serial_port)}"
    if [ -z "$port" ]; then
      echo "No USB serial port found." >&2
      exit 1
    fi
    THREEDUINO_PORT="$port" mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--read-first-4k"
    ;;
  java-read-first-8k)
    port="${2:-$(resolve_serial_port)}"
    if [ -z "$port" ]; then
      echo "No USB serial port found." >&2
      exit 1
    fi
    THREEDUINO_PORT="$port" mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--read-first-8k"
    ;;
  java-read-rom-block)
    port="${2:-$(resolve_serial_port)}"
    offset="${3:-0x4000}"
    if [ -z "$port" ]; then
      echo "No USB serial port found." >&2
      exit 1
    fi
    mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--read-rom-block $port $offset"
    ;;
  java-info)
    port="${2:-$(resolve_serial_port)}"
    [ -n "$port" ] || { echo "No USB serial port found." >&2; exit 1; }
    THREEDUINO_PORT="$port" mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--info $port"
    ;;
  java-read-all)
    port="${2:-$(resolve_serial_port)}"
    output="${3:-$PWD/cartridge.3ds}"
    [ -n "$port" ] || { echo "No USB serial port found." >&2; exit 1; }
    THREEDUINO_PORT="$port" mvn -q -f "$JAVA_DIR/pom.xml" compile exec:java -Dexec.args="--read-all $port $output"
    ;;
  *)
    usage
    exit 2
    ;;
esac
