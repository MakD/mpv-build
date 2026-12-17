# Fork addition: fontconfig for libass on Android.
#
# Sourced at the end of depinfo.sh. It turns on libass's fontconfig font
# provider, so libass can find any font the app's fonts.conf lists (such as
# /system/fonts and /product/fonts) and pick a fallback font for each
# character a subtitle's font lacks, in any script.
#
# It edits the tables depinfo.sh has just set instead of rewriting their
# lines, so an upstream change to depinfo.sh merges without touching this
# file. Each edit checks that what it edits is still there and stops the
# build when it is not, so an upstream change it no longer fits fails loudly
# instead of building libass without fontconfig.

_fork_fontconfig_fail () {
	echo >&2 "depinfo-fontconfig.sh: $1 (upstream depinfo.sh changed; update this file)"
	exit 1
}

# expat is fontconfig's XML parser; both are fetched and built before libass.
case " $components " in
	*" libass "*) ;;
	*) _fork_fontconfig_fail "libass is not in components" ;;
esac
case " $components " in
	*" fontconfig "*) ;;
	*) components="${components/ libass / expat fontconfig libass }" ;;
esac

# fontconfig also needs freetype. It is not listed as fontconfig's dependency
# because build.sh rebuilds a dependency each time something needs it, and
# meson refuses to set up a build directory twice; fontconfig comes last in
# dep_libass instead, after freetype.
case " $dep_libass " in
	*" freetype "*) ;;
	*) _fork_fontconfig_fail "dep_libass has no freetype" ;;
esac
case " $dep_libass " in
	*" fontconfig "*) ;;
	*) dep_libass="$dep_libass fontconfig" ;;
esac
dep_fontconfig="expat"

recipe_expat=configure
recipe_fontconfig=fontconfig

# Only the static library: no xmlwf tool, examples, tests or man pages.
args_expat="--without-xmlwf --without-examples --without-tests --without-docbook"

# The same options mpv-build's windows build gives this fontconfig pin, with
# expat instead of libxml2. No fc-cache at install: the cache is built at run
# time, in the <cachedir> the app's fonts.conf names.
args_fontconfig="-Ddoc=disabled -Dtests=disabled -Dtools=disabled -Dcache-build=disabled -Dxml-backend=expat"

# --enable-fontconfig instead of --disable-require-system-font-provider:
# configure then fails when it can't find fontconfig, rather than building a
# libass that silently has no system fonts.
case " $args_libass " in
	*" --enable-fontconfig "*) ;;
	*" --disable-require-system-font-provider "*)
		args_libass="${args_libass/--disable-require-system-font-provider/--enable-fontconfig}"
		;;
	*) _fork_fontconfig_fail "args_libass has no --disable-require-system-font-provider to replace" ;;
esac

# fontconfig.pc names expat only under Requires.private, which a link without
# pkg-config --static leaves out; put it on the Libs: line like libplacebo's
# libc++.
pc_libs_fontconfig="-lexpat"
