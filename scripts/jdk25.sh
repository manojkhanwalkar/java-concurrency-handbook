#!/usr/bin/env bash
# Source this: it sets JAVA_HOME to a JDK 25 for Maven. It keeps JAVA_HOME if that is a JDK 25,
# else takes one from $HOME/.jdks, else stops the script that sourced it.

is_jdk25() {
  [[ -n $1 && -x $1/bin/javac && -x $1/bin/java ]] &&
    "$1/bin/java" -version 2>&1 | grep -qE 'version "25([."+-]|$)'
}

if ! is_jdk25 "${JAVA_HOME:-}"; then
  found=''
  for jdk in "$HOME"/.jdks/*; do
    if is_jdk25 "$jdk"; then found=$jdk; fi
  done
  if [[ -z $found ]]; then
    echo "a JDK 25 is required: set JAVA_HOME to one, or install it under \$HOME/.jdks" >&2
    exit 2
  fi
  export JAVA_HOME=$found
  echo "using the JDK 25 in $JAVA_HOME" >&2
fi
