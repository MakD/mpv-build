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
