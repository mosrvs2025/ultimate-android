#!/usr/bin/env bash
# The films on the front page, made from the app's real pages:  scripts/promo/films.sh WORK_DIR [glass blades trailer]
# Needs ffmpeg, Node with Playwright, Python with numpy, and Java with a Kotlin compiler's jars (KOTLIN_LIB, by default
# the ones that come with Gradle). Nothing is downloaded. Writes docs/readme/NAME.mp4 and NAME.webp.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../.." && pwd); mkdir -p "$1"; work=$(cd "$1" && pwd); shift
[ $# -gt 0 ] || set -- glass blades trailer
docs="$root/docs/readme"

# The app's own Skate game and Cymatics sand, run once to give the trailer what they do.
if [[ " $* " == *" trailer "* ]]; then
  lib=${KOTLIN_LIB:-$(dirname "$(readlink -f "$(command -v gradle)")")/../lib}
  co=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}" -name 'kotlinx-coroutines-core-jvm-*.jar' | sort -V | tail -1)
  std=$(ls "$lib"/kotlin-stdlib-[0-9]*.jar); cp=$co:$std
  for j in kotlin-compiler-embeddable trove4j kotlin-reflect kotlin-script-runtime annotations; do cp=$cp:$(ls "$lib"/$j-*.jar | head -1); done
  s="$root/shared/java/app/ultimate"
  java -Xmx700m -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp "$std:$co" -d "$work/engines.jar" \
    "$s"/skate/{Grip,Ride}.kt "$s"/plate/Plate.kt "$root"/app/src/main/java/app/ultimate/skate/BigScreen.kt "$here"/film-engines.kt
  java -cp "$work/engines.jar:$std:$co" film.Film_enginesKt "$work" > /dev/null
fi

for name in "$@"; do
  case $name in # file name, part of the film shown as the looping preview (from, seconds), its width
    glass) file=one-glass from=0 long=4.6 wide=640 ;;
    blades) file=beat-blades from=1.94 long=3.87 wide=360 ;;
    trailer) file=whats-new from=3.87 long=4.84 wide=640 ;;
  esac
  node "$here/film.js" $name "$work"
  python3 "$here/film-sound.py" $name "$work"
  secs=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$work/$name-raw.mp4")
  most=$(python3 -c "print(int(5.2 * 8192 / $secs - 180))")   # keeps every film under 6 MB
  ffmpeg -v error -y -i "$work/$name-raw.mp4" -i "$work/$name.wav" -c:v libx264 -preset slow -crf 22 -maxrate ${most}k -bufsize $((most * 2))k \
    -pix_fmt yuv420p -r 30 -af volume=-0.8dB -c:a aac -b:a 160k -movflags +faststart -shortest -map_metadata -1 -threads 2 "$docs/$file.mp4"
  for q in 62 50 38 28 20; do # the best preview that stays under 1.5 MB
    ffmpeg -v error -y -ss $from -t $long -i "$work/$name-raw.mp4" -vf "fps=12,scale=$wide:-2:flags=lanczos" -c:v libwebp_anim -loop 0 -q:v $q -compression_level 5 -threads 2 "$docs/$file.webp"
    [ "$(stat -c %s "$docs/$file.webp")" -lt 1500000 ] && break
  done
  rm "$work/$name-raw.mp4" "$work/$name.wav"
done
