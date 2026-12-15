#!/usr/bin/env perl
# Adds the Rubik font to every app theme (styles whose parent contains "Theme").
use strict; use warnings;
my $dir = shift // "app_mojo/src/main/res/values";
my $item = '<item name="android:fontFamily">@font/rubik</item>';
my $count = 0;
for my $f (sort glob("$dir/{themes,styles}*.xml")) {
  open my $in, '<:encoding(UTF-8)', $f or next;
  my $s = do { local $/; <$in> }; close $in;
  my $n = 0;
  $s =~ s{(<style\s+[^>]*parent="[^"]*Theme[^"]*"[^>]*>)(.*?)(</style>)}{
    my ($open, $body, $close) = ($1, $2, $3);
    if ($body !~ /android:fontFamily/) { $body = "\n        $item$body"; $n++; }
    "$open$body$close";
  }gse;
  if ($n) {
    open my $out, '>:encoding(UTF-8)', $f or die "$f: $!";
    print $out $s; close $out;
    print "$f: font added to $n theme(s)\n"; $count += $n;
  }
}
print "Done: $count theme(s) updated.\n";
