#!/usr/bin/env bash
# Prepares the working directory, then starts Luna, or runs the command given to the container instead.
#
# Luna reads and writes everything under ./data, and the working directory is the persistent volume. At every start
# the data files shipped in the image are copied over the volume, which keeps game definitions in step with the code,
# and files an older image shipped that this one no longer does are deleted, as a git pull would. Files the image does
# not ship, such as saves, logs and generated keys, are never touched. Files mounted under /etc/luna are copied over
# the result, so operators can replace any shipped file. Settings are best changed with LUNA_* environment variables,
# which Luna applies over data/luna.jsonc itself.
set -euo pipefail

readonly IMAGE_DATA=/opt/luna/data
readonly OVERRIDES=/etc/luna
readonly MANIFEST=.luna-image-files

# Shipped files the server rewrites while it runs. The image only provides their first version.
readonly SEED_ONLY=(
  net/blacklisted_addresses.txt
)

declare -A mounts=()
while read -r _ _ _ _ mount_point _; do
  mounts["$mount_point"]=1
done < /proc/self/mountinfo

# Whether a path under data/ is, or is inside, something mounted into the container. Those belong to the operator and
# are never written or deleted.
is_mounted() {
  local path="$PWD/data/$1"
  while [[ $path != "$PWD/data" ]]; do
    [[ -n ${mounts[$path]:-} ]] && return 0
    path=${path%/*}
  done
  return 1
}

is_seed_only() {
  local file
  for file in "${SEED_ONLY[@]}"; do
    [[ $1 == "$file" ]] && return 0
  done
  return 1
}

# Copies a file to the given path under data/, creating its folder.
install_data_file() {
  local target="data/$2" directory
  directory=$(dirname -- "$target")
  if ! { [[ -d $directory ]] || mkdir -p -- "$directory"; } || ! cp -- "$1" "$target"; then
    echo "luna: cannot write $PWD/$target. $PWD must be writable by uid $(id -u), and files should be mounted" \
      "under $OVERRIDES rather than inside $PWD/data, where the container runtime creates their folders as root." >&2
    exit 1
  fi
}

shipped=$(cd "$IMAGE_DATA" && find . -type f | sed 's|^\./||' | LC_ALL=C sort)

if [[ -f $MANIFEST ]]; then
  while IFS= read -r file; do
    if [[ -n $file ]] && ! is_seed_only "$file" && ! is_mounted "$file"; then
      rm -f -- "data/$file"
    fi
  done < <(LC_ALL=C comm -23 "$MANIFEST" - <<< "$shipped")
fi

while IFS= read -r file; do
  if is_mounted "$file" || { is_seed_only "$file" && [[ -e data/$file ]]; }; then
    continue
  fi
  install_data_file "$IMAGE_DATA/$file" "$file"
done <<< "$shipped"
printf '%s\n' "$shipped" > "$MANIFEST"

# Kubernetes Secret and ConfigMap folders hold their real files in hidden ..data folders, reached through symlinks.
if [[ -d $OVERRIDES ]]; then
  while IFS= read -r file; do
    if ! is_mounted "$file"; then
      install_data_file "$OVERRIDES/$file" "$file"
      echo "luna: copied $OVERRIDES/$file to data/$file"
    fi
  done < <(cd "$OVERRIDES" && find -L . -type f ! -path '*/..*' | sed 's|^\./||' | LC_ALL=C sort)
fi

if (( $# > 0 )); then
  exec "$@"
fi

# The bank PIN and IP hashing keys are created under user.home, which has to be on the volume with the saves.
read -r -a java_opts <<< "${JAVA_OPTS:-}"
exec java -Duser.home="$PWD" "${java_opts[@]}" -cp '/opt/luna/lib/*' io.luna.Luna
