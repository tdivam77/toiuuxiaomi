# Waits in the shell so that the helper can be started without Wi-Fi. $1 = APK of the app, $2 = folder only the app and the shell can write, $3 = own folder.
# Ends by itself when the app is updated or removed; Android ends it when USB debugging is switched off. Only the names of the files count, never their content.
o=$(cat "$3/wait.pid" 2>/dev/null)
[ -n "$o" ] && [ "$o" != $$ ] && tr '\0' ' ' < /proc/$o/cmdline 2>/dev/null | grep -qF "wait.sh $1 " && exit 0
echo $$ > "$3/wait.pid"
while [ -e "$1" ]; do
  [ -e "$2/ping" ] && rm -f "$2/ping"
  if [ -e "$2/knock" ]; then
    rm -f "$2/knock"
    CLASSPATH="$1" app_process /system/bin --nice-name=toiuuxiaomid vn.toiuuxiaomi.Daemon >/dev/null 2>&1 </dev/null
  fi
  sleep 10
done
