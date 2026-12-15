#!/usr/bin/env perl
# Replaces the old launcher logo used as the version icon with the Skayber logo.
use strict; use warnings;
use File::Find; use File::Copy;
my $main = shift // "app_mojo/src/main";
my $src  = "scripts/assets/version_icon.png";
my (%res, %want, %seen_java);

find(sub {
  return unless -f;
  if ($File::Find::dir =~ m{/res/(?:drawable|mipmap)[^/]*$} && /^([a-z0-9_]+)(?:\.9)?\.(png|webp|xml|jpg)$/) {
    push @{ $res{$1} }, $File::Find::name;
  } elsif (/\.(java|kt)$/) {
    my $file = $_;
    open my $h, '<', $file or return; local $/; my $code = <$h>; close $h;
    if ($file =~ /(Instance.*Icon|Icon(Provider|Cache)|VersionSpinner|InstanceAdapter)/i) {
      $seen_java{$_}{$file} = 1 for $code =~ /R\.(?:drawable|mipmap)\.([a-z0-9_]+)/g;
    }
  }
}, "$main/res", "$main/java");

# only names that are clearly the old logo or the default version icon
for my $n (keys %res) {
  next if $n =~ /^skayber_|notif|stat_|background|^bg_/;
  my $logo_name  = $n =~ /(mojo|pojav).*(full|logo|icon)|^ic_(mojo|pojav)$|^(mojo|pojav)$/;
  my $in_icon_code = $seen_java{$n} && $n =~ /mojo|pojav|default|full|logo/;
  $want{$n} = 1 if $logo_name || $in_icon_code;
}

for my $n (sort keys %want) {
  unlink @{ $res{$n} };
  mkdir "$main/res/drawable-nodpi";
  copy($src, "$main/res/drawable-nodpi/$n.png") or die "copy: $!";
  print "replaced: $n\n";
}
if (!%want) {
  print "No old logo matched. Candidates:\n";
  print "  $_\n" for sort grep { /mojo|pojav|logo|full|default/ || $seen_java{$_} } keys %res;
}
print "Done: ", scalar(keys %want), " icon(s) replaced.\n";
