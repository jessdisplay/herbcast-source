export XDG_CONFIG_HOME=/home/claude/test/cfg
case $1 in
 app) nohup /tmp/tvr serve >/home/claude/test/app.out 2>&1 & echo $! > /home/claude/test/app.pid;;
 tv) shift; nohup python3 /home/claude/test/mocktv.py "$@" >/home/claude/test/tv.out 2>&1 & echo $! > /home/claude/test/tv.pid;;
esac
