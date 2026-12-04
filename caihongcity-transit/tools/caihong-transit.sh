#!/usr/bin/env sh
# 彩虹市：交通 · 线路图工具（Linux / macOS）
#
# 用法：
#   ./caihong-transit.sh doctor
#   ./caihong-transit.sh import-rmp ~/Downloads/city.json --id egg-city
#   ./caihong-transit.sh tool
#
# 找不到游戏目录时，脚本会停下，并且不会替你猜；要么用环境变量，带上 --game-dir：
#   ./caihong-transit.sh --game-dir ~/mc/server doctor

set -e

DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
JAR=""
for candidate in "$DIR"/caihongcity-transit-tool*.jar; do
  if [ -f "$candidate" ]; then
    JAR="$candidate"
    break
  fi
done

if [ -z "$JAR" ]; then
  echo "找不到工具 jar（应该和本脚本放在同一目录）" >&2
  echo "如果是从模组 jar 里解出来的，请确认 tools/ 目录完整" >&2
  exit 1
fi

if ! command -v java >/dev/null 2>&1; then
  echo "找不到 java，请先安装 JDK 17 或更高版本" >&2
  exit 1
fi

if [ -n "${CAIHONG_GAME_DIR:-}" ]; then
  exec java -jar "$JAR" --game-dir "$CAIHONG_GAME_DIR" "$@"
fi

exec java -jar "$JAR" "$@"
