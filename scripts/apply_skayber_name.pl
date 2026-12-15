#!/usr/bin/env perl
# Sets the app's visible name (application label and launcher entry) to "skayber lancher".
use strict; use warnings;
my $f = shift // "app_mojo/src/main/AndroidManifest.xml";
my $name = "skayber lancher";
open my $in, '<:encoding(UTF-8)', $f or die "$f: $!";
my $s = do { local $/; <$in> }; close $in;

sub relabel {
  my ($tag) = @_;
  $tag =~ s/android:label\s*=\s*"[^"]*"/android:label="$name"/
    or $tag =~ s/^(<[\w\-]+)/$1 android:label="$name"/;
  return $tag;
}

# the <application> tag
$s =~ s{(<application\b[^>]*>)}{relabel($1)}e or die "no <application> in $f\n";

# the activity (or alias) that owns the home-screen icon
$s =~ s{(<(activity|activity-alias)\b(?:[^>"]|"[^"]*")*?(?<!/)>)(.*?</\2>)}{
  my ($open, $rest) = ($1, $3);
  $open = relabel($open) if $rest =~ /android\.intent\.category\.LAUNCHER/;
  $rest =~ s{(<intent-filter\b[^>]*?)\s+android:label\s*=\s*"[^"]*"}{$1}g
    if $rest =~ /android\.intent\.category\.LAUNCHER/;
  "$open$rest";
}gse;

open my $out, '>:encoding(UTF-8)', $f or die "$f: $!";
print $out $s; close $out;
print "App name set to: $name\n";
