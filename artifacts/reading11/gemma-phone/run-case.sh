#!/system/bin/sh
set -u
cd /data/local/tmp/mark1-gemma11 || exit 1
case_id="$1"
case "$case_id" in D0190|D0198) ;; *) exit 2 ;; esac
read start rest < /proc/uptime
./llama-mtmd-cli -m base-Q4_K_M.gguf --mmproj mmproj-q8.gguf --lora explain-lora.gguf --image "$case_id/0.png,$case_id/1.png,$case_id/2.png,$case_id/3.png,$case_id/4.png" -f "$case_id/prompt.txt" --jinja --chat-template "$(cat no-thinking.jinja)" --image-min-tokens 64 --image-max-tokens 64 --no-mmproj-offload -ngl 0 --no-warmup -c 1536 -b 128 -ub 128 -t 4 -tb 4 --temp 0 -n 512 --log-colors off > "$case_id/stdout.txt" 2> "$case_id/stderr.txt" &
pid=$!
while [ -r "/proc/$pid/status" ]; do
  awk '/^VmHWM:/ {print $2}' "/proc/$pid/status" 2>/dev/null
  sleep 0.25
done > "$case_id/memory-kib.txt"
wait "$pid"
rc=$?
read end rest < /proc/uptime
echo "$start $end $rc" > "$case_id/time.txt"
exit "$rc"
