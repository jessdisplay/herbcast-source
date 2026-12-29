cd /home/claude/test
run(){ rm -f /tmp/playing /tmp/unblocked /tmp/netdown /tmp/asleep /tmp/stuck /tmp/link /tmp/noplay jc13/youtube.txt jc13/off.json jc13/playlists.json; echo "=== $1"; timeout ${2:-110} python3 $1.py 2>&1 | grep -v -E "Picked|agent-proxy|connect_rejected|^If a host|^Allowed dom|^Use the Read|more$|oldest" | cut -c1-${3:-230}; }
