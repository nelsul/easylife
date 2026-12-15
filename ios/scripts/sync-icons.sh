#!/bin/sh
# Copies the food icons (design/icons/*.svg) into the app's asset catalog as "icon-<name>" image
# sets, kept as vectors. Run it after adding or changing an icon, then add the icon to
# ios/EasyLife/UI/FoodIcons.swift (its category and its names).
set -eu
cd "$(dirname "$0")/.."
dest=EasyLife/Resources/Assets.xcassets/Icons
rm -rf "$dest"
mkdir -p "$dest"
printf '{"info":{"author":"xcode","version":1},"properties":{"provides-namespace":false}}\n' > "$dest/Contents.json"
for svg in ../design/icons/*.svg; do
  name=$(basename "$svg" .svg)
  set_dir="$dest/icon-$name.imageset"
  mkdir -p "$set_dir"
  cp "$svg" "$set_dir/$name.svg"
  printf '{"images":[{"filename":"%s.svg","idiom":"universal"}],"info":{"author":"xcode","version":1},"properties":{"preserves-vector-representation":true}}\n' "$name" > "$set_dir/Contents.json"
done
echo "$(ls "$dest" | grep -c imageset) icons in $dest"
