#!/usr/bin/env bash
# Fork addition: fontconfig, through the shared meson recipe.
#
# fontconfig's src/meson.build builds the library with both_libraries(), which
# makes a libfontconfig.so beside the .a whatever default_library says. With a
# .so in the prefix, libass and libmpv.so would link the shared library, which
# the AAR does not ship, and libmpv.so would fail to load. So this builds the
# static library only (mpv-build's windows build makes the same edit), then
# checks that no shared one was installed.
#
# Needs gperf on the host (include/download-sdk.sh installs it): the crossfile
# sets wrap_mode=nodownload, so meson can't fetch fontconfig's gperf fallback.
#
# Usage: fontconfig.sh <build|clean> <component>   (run from deps/<component>)
set -euo pipefail

action=$1
component=${2:?usage: fontconfig.sh <build|clean> <component>}
here="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
. ../../include/depinfo.sh
. ../../include/path.sh # $SED on macOS, $prefix_dir

fork_meson_min=1.11.0
fork_meson_pin=1.12.1
if [ "$action" = build ]; then
	have=$(meson --version 2>/dev/null || echo 0)
	if [ "$(printf '%s\n%s\n' "$fork_meson_min" "$have" | sort -V | head -n1)" != "$fork_meson_min" ]; then
		venv="$(cd ../.. && pwd)/deps/.fork-meson-$fork_meson_pin"
		if [ ! -x "$venv/bin/meson" ]; then
			echo "fontconfig.sh: meson $have is older than $fork_meson_min; installing meson $fork_meson_pin in $venv"
			python3 -m venv "$venv"
			"$venv/bin/python" -m pip install --quiet "meson==$fork_meson_pin"
		fi
		export PATH="$venv/bin:$PATH"
	fi
	echo "fontconfig.sh: using meson $(meson --version)"
fi

if [ "$action" = build ]; then
	${SED:-sed} -i 's/both_libraries/library/g' src/meson.build
fi

"$here/meson.sh" "$action" "$component"

if [ "$action" = build ]; then
	if compgen -G "$prefix_dir/lib/libfontconfig.so*" >/dev/null; then
		echo >&2 "fontconfig.sh: a shared libfontconfig was installed into $prefix_dir/lib"
		exit 1
	fi
	if [ ! -f "$prefix_dir/lib/libfontconfig.a" ]; then
		echo >&2 "fontconfig.sh: no libfontconfig.a in $prefix_dir/lib"
		exit 1
	fi
fi
