"""python drive.py open: wait:1 "tap:Search" "text:paper" shot:search back: crash:   Steps are listed in phone.py. Pictures go to WALK_OUT."""
import sys
from phone import do
missed = 0
for step in sys.argv[1:]:
    at = do(step)
    if at == 'out': sys.exit('Another app is in front, stopping before: ' + step)
    missed += at is None
sys.exit(1 if missed else 0)
