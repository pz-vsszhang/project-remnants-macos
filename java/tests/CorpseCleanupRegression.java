package npcfw.safehouse;

import npcfw.safehouse.SafehouseHaulerJob.DirectCorpseCleanup;
import zombie.iso.IsoGridSquare;

public class CorpseCleanupRegression {
   public static void main(String[] args) {
      FactionBase.CorpseZone zone = new FactionBase.CorpseZone(12, 34, 0);
      for (int x = 11; x <= 13; x++) {
         for (int y = 33; y <= 35; y++) {
            IsoGridSquare tile = new IsoGridSquare(null, null, x, y, 0);
            assert SafehouseHaulerJob.atCorpseZone(tile, zone) == (x == 12 && y == 34);
            zone.z = 1;
            assert !SafehouseHaulerJob.atCorpseZone(tile, zone);
            zone.z = 0;
         }
      }
      System.out.println("PASS S09 exact tile, eight neighbors and different floor");

      DirectCorpseCleanup blocked = new DirectCorpseCleanup(0);
      assert !blocked.canScan(true, true);
      assert blocked.result().startsWith("partial: moved 0") && blocked.result().contains("vehicle");
      blocked = new DirectCorpseCleanup(2);
      assert !blocked.canScan(true, true);
      assert blocked.result().startsWith("partial: moved 2") && blocked.result().contains("vehicle");
      DirectCorpseCleanup clear = new DirectCorpseCleanup(0);
      assert clear.canScan(false, true) && clear.result() == null;
      clear.deferred = true;
      clear.endSweep();
      assert clear.result() == null;
      clear.endSweep();
      assert clear.result().startsWith("completed: moved 0");
      System.out.println("PASS S10 vehicle obstruction, deferred sweep and empty safehouse");
   }
}
