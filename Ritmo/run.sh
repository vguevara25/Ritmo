#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
mkdir -p out
javac -d out src/ritmo/*.java
if [ "$1" = "test" ]; then
  java -cp out ritmo.SelfTest
else
  java -cp out ritmo.Main
fi
