test_sheet.png is a printable (or on-screen) sheet of QR codes that match the bundled
"Sample batch (demo)" list, so you can test the whole pipeline without real packs.

Expected results when scanning this sheet:
  VALID  ...... green tick
  EXPIRED ..... amber clock
  INVALID ..... red cross
  DUPLICATE pair (same code twice in one frame) ..... amber "!" on both

Tips: print at A4 or show it on a laptop screen (turn brightness up, avoid glare).
To test your own list: create a .txt/.csv with one code per line, import it in the app,
and generate matching QR/DataMatrix codes with any online generator.
For real medicine packs use GS1 DataMatrix / GS1-128 codes and test on the actual packaging.
