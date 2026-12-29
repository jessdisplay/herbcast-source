cd /home/user/tv; python3 adbd.py &
/home/user/jdk/bin/java -cp cls:ok.jar:json.jar fish.wonder.tvremote.Desk > desk.log 2>&1 &
sleep ${1:-880}; pkill -x java; pkill -x python3
