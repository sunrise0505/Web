#!/usr/bin/env bash
# 供开发、打包和演示启动脚本 source，统一选用 JDK 21。
select_java_21() {
  local home version
  for home in "$@"; do
    [[ -n "$home" && -x "$home/bin/java" ]] || continue
    version="$("$home/bin/java" -version 2>&1)" || continue
    if grep -Eq '^(openjdk|java) version "21([.+-]|")' <<< "$version"; then
      export JAVA_HOME="$home"
      export PATH="$JAVA_HOME/bin:$PATH"
      return 0
    fi
  done
  return 1
}

if select_java_21 "${JAVA_HOME:-}"; then return 0; fi

if [[ "$(uname -s)" == "Darwin" ]] && select_java_21 \
  /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home \
  /usr/local/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home \
  "$(/usr/libexec/java_home -F -v 21 2>/dev/null || true)"; then
  return 0
fi

# PATH 也可能已配置 JDK 21。找到实际安装目录后再设置 JAVA_HOME，供 Maven 使用。
path_java_home="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^[[:space:]]*java\.home = //p')" || path_java_home=''
if select_java_21 "$path_java_home"; then
  unset path_java_home
  return 0
fi
unset path_java_home

echo '本课程要求 JDK 21，请安装并将 JAVA_HOME 指向 JDK 21。' >&2
return 1
