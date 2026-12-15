#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

threads=${1:-$(nproc)}
chunk=${2:-256}
if [[ ! -r ../data/schedule.bin ]]; then
    echo "Missing data/schedule.bin. Run student-java/gen.sh first." >&2
    exit 1
fi

./build.sh
results=$(mktemp -d)
trap 'rm -rf -- "$results"' EXIT
failed=0

check_version() {
    local impl=$1
    shift
    echo "Checking $impl"
    if java -Xmx1g -cp out lab3.Stage1Main --schedule ../data/schedule.bin \
            --queries ../data/queries.txt --impl "$impl" "$@" > "$results/$impl.txt" &&
            ./check.sh "$results/$impl.txt"; then
        return
    fi
    failed=1
}

check_version seq
check_version static --threads "$threads"
check_version forkjoin --threads "$threads" --chunk "$chunk"
exit "$failed"
