#!/bin/bash
# Renders the YouTube / Play promo video and its thumbnail for NetSentry, from the app's real
# screens (store_assets/screens, taken by the CI screenshot job), with a voice-over and original
# music:
#
#   CARTESIA_API_KEY=... bash scripts/promo_video.sh     # or without a key: the Mac's voice
#
# Writes store_assets/netsentry-promo.mp4 (1920x1080, 30 fps, about 45 s) and
# store_assets/youtube-thumbnail-1280x720.png. Needs ffmpeg (FFMPEG=/path to choose one),
# ImageMagick 7 (magick) and macOS's `say`. VOICE=Rishi (or any `say -v '?'` voice) changes the
# narrator.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
FF=${FFMPEG:-"/Users/anupampradhan/Documents/call-assistant (1)/meetily/frontend/src-tauri/binaries/ffmpeg-x86_64-apple-darwin"}
VOICE=${VOICE:-Rishi} # Indian English
# For a studio voice, pass a Cartesia API key in CARTESIA_API_KEY (it is never printed);
# CARTESIA_VOICE picks the voice. Without a key the Mac's own voice ($VOICE) is used.
CARTESIA_KEY=${CARTESIA_API_KEY:-}
CARTESIA_VOICE=${CARTESIA_VOICE:-4459a9a5-69d6-4680-b970-e13dc51845b6} # Siya: gentle Indian female
CARTESIA_MODEL=${CARTESIA_MODEL:-sonic-3.6}
CARTESIA_LANG=${CARTESIA_LANG:-en}         # e.g. hi for Hindi (write the lines in Devanagari)
CARTESIA_EMOTION=${CARTESIA_EMOTION:-}     # optional, e.g. excited
CARTESIA_SPEED=${CARTESIA_SPEED:-1.0}
SCREENS="$ROOT/store_assets/screens"
ICON="$ROOT/fastlane/metadata/android/en-US/images/icon.png"
OUT="$ROOT/store_assets"
W="$ROOT/build/promo"
FD="$ROOT/store_assets/fonts/BarlowSemiCondensed-SemiBold.ttf"
FM="$ROOT/store_assets/fonts/BarlowSemiCondensed-Medium.ttf"
FB="$ROOT/store_assets/fonts/Barlow-Medium.ttf"
FR="$ROOT/store_assets/fonts/Barlow-Regular.ttf"
ENC=(-c:v libx264 -preset medium -crf 18 -pix_fmt yuv420p -r 30)
T=0.6 # length of each transition

[ -x "$FF" ] || { echo "ffmpeg not found: set FFMPEG=/path/to/ffmpeg" >&2; exit 1; }
RAW="$ROOT/notes/video/decl2-raw.mp4"
[ -f "$RAW" ] || { echo "Missing $RAW (the phone recording)" >&2; exit 1; }
mkdir -p "$W/vo" "$W/mus" "$OUT"
cd "$W"

# Seconds of audio or video in a file.
# ffmpeg exits with an error when given no output file, which pipefail would turn into a silent
# stop of the whole script, so its status is ignored here.
duration() { { "$FF" -hide_banner -i "$1" 2>&1 || true; } | sed -n 's/.*Duration: \([0-9:.]*\).*/\1/p' | awk -F: '{print $1*3600+$2*60+$3}'; }
calc() { awk "BEGIN{print $*}"; }

# ---------------------------------------------------------------- voice-over, one line per scene
lines=(
  "Meet NetSentry. A firewall that lives on your phone."
  "Tap the eye, and NetSentry starts watching every app that goes online. No root, no account."
  "Block any app on Wi-Fi or mobile data with a single tap. It simply can't connect anymore."
  "See every connection live, and exactly what was blocked."
  "Follow your data around the world, country by country."
  "Trackers, data limits, schedules and more. All on your phone, nothing sent to us."
  "Download NetSentry, free on Google Play."
)
# Writes vo/vo<index>.wav for one line: Cartesia when a key is given, the Mac's voice otherwise.
voice_line() {
  if [ -n "$CARTESIA_KEY" ]; then
    local body code
    body=$(python3 -c 'import json,sys; b={"model_id":sys.argv[2],"transcript":sys.argv[1],"voice":{"mode":"id","id":sys.argv[3]},"language":sys.argv[4],"output_format":{"container":"wav","encoding":"pcm_s16le","sample_rate":44100}}; g={"speed":float(sys.argv[5])}; g.update({"emotion":sys.argv[6]} if sys.argv[6] else {}); b["generation_config"]=g; print(json.dumps(b))' "$2" "$CARTESIA_MODEL" "$CARTESIA_VOICE" "$CARTESIA_LANG" "$CARTESIA_SPEED" "$CARTESIA_EMOTION")
    code=$(curl -s -o "vo/vo$1.wav" -w '%{http_code}' -X POST https://api.cartesia.ai/tts/bytes \
      -H "Authorization: Bearer $CARTESIA_KEY" -H "Cartesia-Version: 2026-08-14" \
      -H "Content-Type: application/json" --data-raw "$body")
    if [ "$code" = 200 ]; then return; fi
    echo "Cartesia voice failed for line $1 (HTTP $code); using the Mac voice" >&2
  fi
  say -v "$VOICE" -r 175 -o "vo/vo$1.aiff" "$2"
  "$FF" -y -v error -i "vo/vo$1.aiff" -ar 44100 "vo/vo$1.wav"
}
for i in "${!lines[@]}"; do voice_line "$i" "${lines[$i]}"; done
if [ -n "$CARTESIA_KEY" ]; then echo "Narration: Cartesia $CARTESIA_MODEL"; else echo "Narration: Mac voice $VOICE"; fi

# Each scene lasts as long as its line plus a breath, and never less than its minimum.
# The live scenes last at least as long as their clips.
mins=(4.2 9.5 9.5 8.0 6.5 6.4 4.8)
durs=()
for i in "${!lines[@]}"; do
  len=$(duration "vo/vo$i.wav")
  durs[$i]=$(calc "($len + 1.3 > ${mins[$i]}) ? $len + 1.3 : ${mins[$i]}")
done

# ---------------------------------------------------------------- still layers
magick -size 1920x1080 gradient:"#2A1430"-"#170D1C" bg.png
magick -size 1000x1000 radial-gradient:"#FF8A3D"-none -channel A -evaluate multiply 0.55 +channel glow.png
magick -size 900x900 radial-gradient:"#F0386B"-none -channel A -evaluate multiply 0.45 +channel glow2.png

rounded() { # src size radius out
  # In separate steps: done in one command, the mask wiped out an image that has no alpha
  # channel of its own (the store icon), leaving a blank square.
  magick "$1" -resize "$2x$2" -alpha set round_src.png
  magick -size "$2x$2" xc:none -fill white -draw "roundrectangle 0,0 $(($2-1)),$(($2-1)) $3,$3" round_mask.png
  magick round_src.png round_mask.png -compose DstIn -composite round_cut.png
  magick round_cut.png \( +clone -background black -shadow 55x22+0+14 \) +swap -background none -layers merge +repage "$4"
}
rounded "$ICON" 240 56 icon.png

text() { # out font size colour text
  magick -background none -fill "$4" -font "$2" -pointsize "$3" -interline-spacing -6 label:"$5" "$1"
}

phone() { # screen out
  magick "$1" -resize x860 scr0.png
  local w h
  w=$(magick identify -format %w scr0.png); h=$(magick identify -format %h scr0.png)
  magick scr0.png \( -size "${w}x${h}" xc:none -fill white -draw "roundrectangle 0,0 $((w-1)),$((h-1)) 38,38" \) \
    -compose DstIn -composite scr1.png
  magick -size "$((w+28))x$((h+28))" xc:none -fill "#0A0F1E" -draw "roundrectangle 0,0 $((w+27)),$((h+27)) 52,52" \
    scr1.png -geometry +14+14 -compose over -composite \
    \( +clone -background black -shadow 60x34+0+26 \) +swap -background none -layers merge +repage "$2"
}

# ---------------------------------------------------------------- animation helpers (ffmpeg filters)
BACK='(1+2.70158*pow(P-1,3)+1.70158*pow(P-1,2))' # ease out with a little overshoot
glows='[1]format=rgba[g1];[2]format=rgba[g2];[0][g1]overlay=x=1120+150*sin(t*0.6):y=-380+90*cos(t*0.5):eval=frame[b1];[b1][g2]overlay=x=-260+110*cos(t*0.55):y=430+70*sin(t*0.7):eval=frame[o0]'
base() { echo "-loop 1 -t $1 -i bg.png -loop 1 -t $1 -i glow.png -loop 1 -t $1 -i glow2.png"; }
# Fades in and rises 30 px into place: input start x y previous
rise() { echo "[$1]format=rgba,fade=in:st=$2:d=0.5:alpha=1[l$1];[$5][l$1]overlay=x=$3:y='$4+if(lt(t,$2),30,if(lt(t,$2+0.5),30*pow(1-(t-$2)/0.5,3),0))':eval=frame[o$1]"; }
riseC() { echo "[$1]format=rgba,fade=in:st=$2:d=0.5:alpha=1[l$1];[$4][l$1]overlay=x=(W-w)/2:y='$3+if(lt(t,$2),30,if(lt(t,$2+0.5),30*pow(1-(t-$2)/0.5,3),0))':eval=frame[o$1]"; }
# Pops in from small, centred on cx cy: input start width cx cy previous [pulse]
pop() {
  local P="min(1,max(0,(t-$2)/0.6))" B
  B=${BACK//P/$P}
  echo "[$1]format=rgba,scale=w='max(4,$3*$B*${7:-1})':h=-1:eval=frame,fade=in:st=$2:d=0.25:alpha=1[l$1];[$6][l$1]overlay=x='$4-w/2':y='$5-h/2':eval=frame[o$1]"
}

# ---------------------------------------------------------------- 0. intro
text title.png "$FD" 132 white "NetSentry"
text slogan.png "$FD" 58 "#FFB089" "A firewall that lives on your phone."
d=${durs[0]}
"$FF" -y -v error $(base "$d") -loop 1 -t "$d" -i icon.png -loop 1 -t "$d" -i title.png -loop 1 -t "$d" -i slogan.png \
  -filter_complex "$glows;$(pop 3 0.15 270 960 330 o0);$(riseC 4 0.55 520 o3);$(riseC 5 0.9 690 o4);[o5]format=yuv420p" \
  "${ENC[@]}" -t "$d" scene0.mp4

# ---------------------------------------------------------------- 1-4. features: words on the left, the app on the right
kickers=("" "One tap" "Per app" "Live log" "World map")
# Two lines per headline: the first in white, the second in the accent colour.
heads1=("" "Protection on" "Block any app" "Every connection," "See where your")
heads2=("" "in one tap." "from the internet." "as it happens." "data goes.")
bodies=("" $'A local VPN on your phone.\nNo root, no account.' $'Wi-Fi or mobile data,\neach app on its own.' $'Spot trackers the moment\nthey call home.' $'Every country your apps\ntalk to, on a globe.')
# Each scene shows the app live (a clip of the real screens) or as a still.
media=("" video:on video:block video:log video:map)

# The live clips: pieces of the real phone recording, cropped to the app (no status bar, no ad, no tab bar).
cut() { "$FF" -y -v error -ss "$2" -to "$3" -i "$RAW" -vf "crop=720:1220:0:80,fps=30" -an -c:v libx264 -preset medium -crf 18 -pix_fmt yuv420p "demo_$1.mp4"; }
cut on 121.5 131
cut block 137 147
cut log 184 194
cut map 212.5 219
"$FF" -y -v error -i demo_on.mp4 -frames:v 1 vfirst.png
magick vfirst.png -resize x860 vscr.png
vw=$(magick identify -format %w vscr.png); vh=$(magick identify -format %h vscr.png)
magick -size "$((vw + 28))x$((vh + 28))" xc:none -fill "#120A16" \
  -draw "roundrectangle 0,0 $((vw + 27)),$((vh + 27)) 52,52" vbezel.png
magick -size "${vw}x${vh}" xc:black -fill white -draw "roundrectangle 0,0 $((vw - 1)),$((vh - 1)) 38,38" vmask.png

for k in 1 2 3 4; do
  d=${durs[$k]}
  # The kicker sits in a filled pill; the headline's second line is in the accent colour.
  magick -background none -fill "#24101F" -font "$FB" -pointsize 30 label:"${kickers[$k]}" -trim +repage kt.png
  kw=$(magick identify -format %w kt.png); kh=$(magick identify -format %h kt.png)
  magick -size "$((kw + 48))x$((kh + 26))" xc:none -fill "#FF8A4C" \
    -draw "roundrectangle 0,0 $((kw + 47)),$((kh + 25)) $(((kh + 26) / 2)),$(((kh + 26) / 2))" \
    kt.png -geometry +24+13 -compose over -composite "k$k.png"
  text h1.png "$FD" 104 white "${heads1[$k]}"
  text h2.png "$FD" 104 white "${heads2[$k]}"
  magick -background none h1.png h2.png -append "h$k.png"
  text "b$k.png" "$FR" 42 "#D9C8D6" "${bodies[$k]}"
  kind=${media[$k]%%:*}; source=${media[$k]#*:}
  hk=$(magick identify -format %h "k$k.png"); hh=$(magick identify -format %h "h$k.png"); hb=$(magick identify -format %h "b$k.png")
  top=$(( (1080 - hk - 22 - hh - 36 - hb) / 2 ))
  f="$glows;$(rise 3 0.15 150 $top o0);$(rise 4 0.3 150 $((top + hk + 22)) o3);$(rise 5 0.5 150 $((top + hk + 22 + hh + 36)) o4)"
  if [ "$kind" = video ]; then
    py=$(( (1080 - vh - 28) / 2 ))
    PY="if(lt(t,0.9),1080-(1080-$py)*${BACK//P/(t/0.9)},$py-20*(t-0.9)/($d-0.9))"
    # The clip holds its first frame while the phone slides in, then plays; its rounded screen
    # sits inside the phone body.
    f="$f;[7]tpad=start_duration=0.7:start_mode=clone,scale=${vw}:${vh},format=rgba[dv];[8]format=gray[mk];[dv][mk]alphamerge[dvm]"
    f="$f;[6][dvm]overlay=14:14:eof_action=repeat[ph];[o5][ph]overlay=x=1170:y='$PY':eval=frame[o6];[o6]format=yuv420p"
    "$FF" -y -v error $(base "$d") -loop 1 -t "$d" -i "k$k.png" -loop 1 -t "$d" -i "h$k.png" -loop 1 -t "$d" -i "b$k.png" \
      -loop 1 -t "$d" -i vbezel.png -i "demo_$source.mp4" -loop 1 -t "$d" -i vmask.png \
      -filter_complex "$f" "${ENC[@]}" -t "$d" "scene$k.mp4"
  else
    phone "$SCREENS/$source.png" "p$k.png"
    ph=$(magick identify -format %h "p$k.png"); py=$(( (1080 - ph) / 2 + 20 ))
    PY="if(lt(t,0.9),1080-(1080-$py)*${BACK//P/(t/0.9)},$py-34*(t-0.9)/($d-0.9))"
    f="$f;[o5][6]overlay=x=1170:y='$PY':eval=frame[o6];[o6]format=yuv420p"
    "$FF" -y -v error $(base "$d") -loop 1 -t "$d" -i "k$k.png" -loop 1 -t "$d" -i "h$k.png" -loop 1 -t "$d" -i "b$k.png" \
      -loop 1 -t "$d" -i "p$k.png" -filter_complex "$f" "${ENC[@]}" -t "$d" "scene$k.mp4"
  fi
done

# ---------------------------------------------------------------- 5. feature chips
chips=("Per-app firewall" "Tracker blocking" "Live connection log" "World map" "Data limits" "Schedules" "WireGuard and Tor" "No root needed")
for c in "${!chips[@]}"; do
  magick -background none -fill white -font "$FB" -pointsize 44 label:"${chips[$c]}" -trim +repage chipt.png
  tw=$(magick identify -format %w chipt.png); th=$(magick identify -format %h chipt.png)
  magick -size "$((tw + 76))x96" xc:none -fill "#FFFFFF22" -stroke "#FFFFFF55" -strokewidth 2 \
    -draw "roundrectangle 1,1 $((tw + 74)),94 47,47" chipt.png -geometry "+38+$(( (96 - th) / 2 ))" -compose over -composite "chip$c.png"
done
text chiphead.png "$FD" 96 white "Your phone, your rules."
d=${durs[5]}
inputs=($(base "$d") -loop 1 -t "$d" -i chiphead.png)
f="$glows;$(riseC 3 0.1 200 o0)"
rows=("0 1 2" "3 4 5" "6 7"); ys=(420 560 700); prev=o3; idx=4; st=0.5
for r in 0 1 2; do
  tot=0; for c in ${rows[$r]}; do tot=$((tot + $(magick identify -format %w "chip$c.png") + 28)); done
  x=$(( (1920 - tot + 28) / 2 ))
  for c in ${rows[$r]}; do
    w=$(magick identify -format %w "chip$c.png")
    inputs+=(-loop 1 -t "$d" -i "chip$c.png")
    P="min(1,max(0,(t-$st)/0.5))"; B=${BACK//P/$P}
    f="$f;[$idx]format=rgba,scale=w='max(4,$w*(0.6+0.4*$B))':h=-1:eval=frame,fade=in:st=$st:d=0.3:alpha=1[c$idx];[$prev][c$idx]overlay=x='$((x + w / 2))-w/2':y='$((${ys[$r]} + 48))-h/2':eval=frame[x$idx]"
    prev=x$idx; idx=$((idx + 1)); x=$((x + w + 28)); st=$(calc "$st + 0.32")
  done
done
"$FF" -y -v error "${inputs[@]}" -filter_complex "$f;[$prev]format=yuv420p" "${ENC[@]}" -t "$d" scene5.mp4

# ---------------------------------------------------------------- 6. outro
text otitle.png "$FD" 120 white "NetSentry"
text osub.png "$FM" 52 "#D9C8D6" "Free on Google Play"
magick -background none -fill "#24101F" -font "$FD" -pointsize 50 label:"Get it on Google Play" -trim +repage btnt.png
bw=$(magick identify -format %w btnt.png); bh=$(magick identify -format %h btnt.png)
magick -size "$((bw + 110))x112" xc:none -fill "#FF8A4C" -draw "roundrectangle 0,0 $((bw + 109)),111 56,56" \
  btnt.png -geometry "+55+$(( (112 - bh) / 2 ))" -compose over -composite \
  \( +clone -background black -shadow 50x18+0+12 \) +swap -background none -layers merge +repage obtn.png
d=${durs[6]}
"$FF" -y -v error $(base "$d") -loop 1 -t "$d" -i icon.png -loop 1 -t "$d" -i otitle.png -loop 1 -t "$d" -i osub.png -loop 1 -t "$d" -i obtn.png \
  -filter_complex "$glows;$(pop 3 0.15 250 960 290 o0);$(riseC 4 0.45 450 o3);$(riseC 5 0.7 600 o4);$(pop 6 0.95 560 960 780 o5 "(1+0.035*sin(2*PI*max(0,t-1.7)/1.0))");[o6]format=yuv420p" \
  "${ENC[@]}" -t "$d" scene6.mp4

# ---------------------------------------------------------------- music: an original loop, long enough for the video
total=$(calc "${durs[0]}+${durs[1]}+${durs[2]}+${durs[3]}+${durs[4]}+${durs[5]}+${durs[6]}-6*$T")
(
  cd mus
  chords=("293.66 369.99 440.00" "246.94 293.66 369.99" "196.00 246.94 293.66" "220.00 277.18 329.63")
  i=0
  for c in "${chords[@]}"; do
    i=$((i + 1)); set -- $c; a=$1; b=$2; g=$3
    ar="if(eq(ld(0),0),2*$a,if(eq(ld(0),1),2*$b,if(eq(ld(0),2),2*$g,if(eq(ld(0),3),4*$a,if(eq(ld(0),4),2*$g,if(eq(ld(0),5),2*$b,if(eq(ld(0),6),2*$a,2*$g)))))))"
    pad="0.045*(sin(2*PI*$a*t)+sin(2*PI*$b*t)+sin(2*PI*$g*t)+0.6*sin(2*PI*$a*1.003*t))*min(1,t/0.5)*min(1,(2.4-t)/0.4)"
    pl="0.10*(sin(2*PI*ld(1)*t)+0.25*sin(4*PI*ld(1)*t))*exp(-7*mod(t,0.3))"
    bass="0.16*sin(2*PI*($a/2)*t)*exp(-2.2*mod(t,1.2))"
    kick="0.30*sin(2*PI*(48+90*exp(-25*mod(t,0.6)))*mod(t,0.6))*exp(-9*mod(t,0.6))"
    hat="0.025*(2*random(5)-1)*exp(-55*mod(t+0.3,0.6))"
    "$FF" -y -v error -f lavfi -i "aevalsrc=exprs='st(0,mod(floor(t/0.3),8));st(1,$ar);$pad+$pl+$bass+$kick+$hat':s=44100:d=2.4" -ac 1 "bar$i.wav"
  done
  loops=$(awk "BEGIN{print int($total/9.6)+2}")
  : > all.txt
  for _ in $(seq "$loops"); do printf "file 'bar1.wav'\nfile 'bar2.wav'\nfile 'bar3.wav'\nfile 'bar4.wav'\n" >> all.txt; done
  "$FF" -y -v error -f concat -i all.txt -c copy raw.wav
  "$FF" -y -v error -i raw.wav -af "lowpass=f=7000,aecho=0.8:0.6:180|360:0.25|0.15,highpass=f=35,volume=1.4,afade=t=in:d=1.2,atrim=0:$total,afade=t=out:st=$(calc "$total-2.5"):d=2.5" \
    -ac 2 -ar 44100 music.wav
)

# ---------------------------------------------------------------- join: transitions, voice-over and ducked music
transitions=(fade smoothleft smoothleft smoothup circleopen fade)
vf=""; prev="0"; offset=0; delays=()
delays[0]=450
for k in 1 2 3 4 5 6; do
  offset=$(calc "$offset + ${durs[$((k - 1))]} - $T")
  delays[$k]=$(calc "int(($offset + 0.45) * 1000)")
  vf="$vf[$prev][$k]xfade=transition=${transitions[$((k - 1))]}:duration=$T:offset=$offset[v$k];"
  prev="v$k"
done
af=""; mix=""
for k in 0 1 2 3 4 5 6; do af="$af[$((k + 7))]adelay=${delays[$k]}:all=1[a$k];"; mix="$mix[a$k]"; done
"$FF" -y -v error \
  -i scene0.mp4 -i scene1.mp4 -i scene2.mp4 -i scene3.mp4 -i scene4.mp4 -i scene5.mp4 -i scene6.mp4 \
  -i vo/vo0.wav -i vo/vo1.wav -i vo/vo2.wav -i vo/vo3.wav -i vo/vo4.wav -i vo/vo5.wav -i vo/vo6.wav -i mus/music.wav \
  -filter_complex "${vf}[$prev]format=yuv420p[v];${af}${mix}amix=inputs=7:normalize=0,aresample=44100,aformat=channel_layouts=stereo,volume=1.6,asplit[vo][sc];[14]volume=0.7[m];[m][sc]sidechaincompress=threshold=0.02:ratio=8:attack=15:release=350[md];[md][vo]amix=inputs=2:normalize=0,alimiter=limit=0.9,atrim=0:$total[mixed];[mixed]loudnorm=I=-14:TP=-1.5:LRA=11,aresample=44100[a]" \
  -map "[v]" -map "[a]" "${ENC[@]}" -c:a aac -b:a 192k -movflags +faststart -t "$total" "$OUT/netsentry-promo.mp4"

# ---------------------------------------------------------------- thumbnail
"$FF" -y -v error -sseof -0.3 -i demo_on.mp4 -frames:v 1 vlast.png
magick vlast.png -resize x860 thscr.png
tw=$(magick identify -format %w thscr.png); th=$(magick identify -format %h thscr.png)
magick thscr.png \( -size "${tw}x${th}" xc:none -fill white -draw "roundrectangle 0,0 $((tw-1)),$((th-1)) 38,38" \) -compose DstIn -composite thphone0.png
magick thphone0.png -resize x700 -background none -rotate -7 thphone.png
magick -size 1280x720 gradient:"#2A1430"-"#170D1C" \
  \( glow.png -resize 820x820 \) -geometry +560-260 -composite \
  \( glow2.png -resize 700x700 \) -geometry -220+300 -composite \
  thphone.png -geometry +800+20 -composite \
  \( icon.png -resize 96x96 \) -geometry +64+52 -composite \
  -font "$FD" -pointsize 48 -fill white -annotate +172+118 "NetSentry" \
  -font "$FD" -pointsize 120 -fill white -annotate +58+320 "Block any app" \
  -annotate +58+450 "in one tap" \
  -fill "#FF8A4C" -draw "roundrectangle 64,520 600,606 43,43" \
  -font "$FD" -pointsize 50 -fill "#24101F" -annotate +104+580 "Free firewall, no root" \
  -strip "$OUT/youtube-thumbnail-1280x720.png"

# ---------------------------------------------------------------- a contact sheet to check the edit
# Twelve frames spread over the whole video, however long it turned out.
length=$(duration "$OUT/netsentry-promo.mp4")
frame=0
for t in $(awk -v d="$length" 'BEGIN{for (k = 0; k < 12; k++) printf "%.2f ", 0.8 + k * (d - 1.6) / 11}'); do
  frame=$((frame + 1))
  "$FF" -y -v error -ss "$t" -i "$OUT/netsentry-promo.mp4" -frames:v 1 -vf scale=480:-1 "f_$frame.png"
done
magick f_1.png f_2.png f_3.png f_4.png +append c1.png
magick f_5.png f_6.png f_7.png f_8.png +append c2.png
magick f_9.png f_10.png f_11.png f_12.png +append c3.png
magick c1.png c2.png c3.png -append contact.png
echo "Video: $OUT/netsentry-promo.mp4 ($(duration "$OUT/netsentry-promo.mp4") s)"
echo "Thumbnail: $OUT/youtube-thumbnail-1280x720.png"
echo "Contact sheet: $W/contact.png"
