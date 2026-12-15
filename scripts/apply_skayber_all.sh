#!/usr/bin/env bash
# Cleans up old intro files, then wires the icons and the font.
cd "$(dirname "${BASH_SOURCE[0]}")/.." || exit 1
rm -f app_mojo/src/main/res/raw/skayber_intro.wav app_mojo/src/main/res/drawable-nodpi/skayber_intro_logo.png
perl scripts/apply_skayber_icons.pl
perl scripts/apply_skayber_font.pl
perl scripts/apply_skayber_name.pl
perl scripts/apply_skayber_version_icon.pl
