cd /home/user/rob/p; python3 /home/user/tv/adbd.py & A=$!
timeout 200 /home/user/jdk/bin/java -Xmx2g -Drobolectric.dependency.repo.url=https://repo1.maven.org/maven2 -cp "co:$(cat cpx.txt):a11.jar" org.junit.runner.JUnitCore fish.wonder.tvremote.StartTest > rob.log 2>&1; echo "exit $?" >> rob.log; kill $A
