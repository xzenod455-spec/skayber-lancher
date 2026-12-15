#!/usr/bin/env perl
# Replaces the icon of every preference entry with a Skayber icon,
# choosing it by keywords found in the entry's key/title/summary/old icon name.
use strict; use warnings;
my $dir = shift // "app_mojo/src/main/res/xml";
my @rules = (
  [qr/(reset|restore|default).*(background|wallpaper)|(background|wallpaper).*(reset|restore|default)/, 'image_reset'],
  [qr/background|wallpaper|image|picture/,                         'image'],
  [qr/lang|english|locale/,                                        'globe'],
  [qr/log|debug|crash/,                                            'file'],
  [qr/sound|audio|volume|music/,                                   'speaker'],
  [qr/mouse|pointer|cursor/,                                       'mouse'],
  [qr/gamepad|control|button|gesture|gyro|joystick|touch|swipe|haptic|vibrat/, 'gamepad'],
  [qr/perform|sustain|fps|speed|vsync|boost|fast/,                 'bolt'],
  [qr/video|render|resolution|display|screen|notch|fullscreen|surface|graphic|vulkan|opengl/, 'video'],
  [qr/java|jvm|ram|alloc|memory|runtime|jre/,                      'java'],
  [qr/download|mod|resource|pack/,                                 'download'],
  [qr/misc|experiment|warn|danger|caution|careful/,                'warn'],
  [qr/folder|directory|storage|path/,                              'folder'],
);
my ($changed, $total) = (0, 0);
for my $f (sort glob("$dir/*.xml")) {
  open my $in, '<:encoding(UTF-8)', $f or next;
  my $s = do { local $/; <$in> }; close $in;
  my $n = 0;
  $s =~ s{(<[A-Za-z][\w.\-]*\s[^<>]*>)}{
    my $t = $1;
    if ($t =~ /((?:android|app):icon)="\@drawable\/([^"]+)"/) {
      my ($old) = ($2);
      my $txt = "";
      while ($t =~ /(?:android|app):(?:key|title|summary|fragment|name|targetClass)="([^"]*)"/g) { $txt .= " $1"; }
      $txt .= " $old" unless $old =~ /^skayber_ic_/;
      $txt = lc $txt;
      my $pick = 'gear';
      for my $r (@rules) { if ($txt =~ $r->[0]) { $pick = $r->[1]; last; } }
      $t =~ s/(?:(android|app):icon)="\@drawable\/[^"]+"/$1:icon="\@drawable\/skayber_ic_$pick"/;
      $n++; $total++;
      my ($k) = $t =~ /android:key="([^"]*)"/;
      print "  ", ($k // "(no key)"), "  [$old]  ->  skayber_ic_$pick\n";
    }
    $t;
  }gse;
  if ($n) {
    open my $out, '>:encoding(UTF-8)', $f or die "$f: $!";
    print $out $s; close $out; $changed++;
    print "== $f : $n icons\n";
  }
}
print "Done: $total icons in $changed files.\n";
print "No icons found in $dir. Icons may be set in Java code; send me the output.\n" if !$total;
