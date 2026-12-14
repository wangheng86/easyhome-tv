#!/bin/sh
# Restore the built-in ChinaHome launcher for the original Sony user.
set -eu
device=${1:?Supply the X9500G adb serial}
sony() { adb -P "${ADB_SERVER_PORT:-5037}" -s "$device" shell "$@"; }
pkg=com.dangbei.TVHomeLauncher
sony pm path "$pkg" | grep -q '^package:'
sony pm default-state --user 0 "$pkg"
sony cmd package set-home-activity --user 0 "$pkg"
sony am start --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME
sony cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME | grep -F "$pkg/"
