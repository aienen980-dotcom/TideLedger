import com.tideledger.mobile.game.items.*;
import com.tideledger.mobile.game.inventory.Grid;
import java.nio.file.*;

public class GameDataTest {
    static int checks = 0;
    static int fails = 0;

    static void ok(boolean cond, String msg) {
        checks++;
        if (!cond) { fails++; System.out.println("FAIL " + msg); }
    }

    static String read(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }

    public static void main(String[] a) throws Exception {
        ItemDb db = ItemDb.load(read("data/guns.json"), read("data/ammo.json"),
                read("data/armor.json"), read("data/loot.json"));
        ok(db.size() == 5 + 6 + 3 + 15, "物品总数 " + db.size());
        ok(db.guns().size() == 5, "枪 5 把");
        ok(db.get("w_ak74n") != null, "AK 存在");
        ok(db.get("w_ak74n").getInt("rpm", 0) == 650, "AK 射速 650");
        ok(db.get("ammo_545_bs").getInt("pen", 0) == 51, "BS 穿深 51");
        ok(db.get("ar_slick").getInt("class", 0) == 6, "Slick 6 级");

        // 网格
        Grid g = new Grid(6, 5);
        ItemDef ak = db.get("w_ak74n");       // 4x2
        ItemDef rifle = db.get("w_svd");      // 5x2
        ItemDef bolt = db.get("l_bolts");     // 1x1

        ok(g.canPlace(ak, 0, 0, false), "AK 可放左上");
        ok(g.place(ak, 0, 0, false), "AK 放入");
        ok(!g.canPlace(rifle, 0, 0, false), "SVD 与 AK 重叠不可放");
        ok(g.canPlace(rifle, 0, 2, false), "SVD 可放第二行");
        ok(g.place(rifle, 0, 2, false), "SVD 放入");
        ok(g.canPlace(bolt, 4, 0, false), "AK 右侧 (4,0) 可放 1x1");
        ok(!g.canPlace(bolt, 5, 5, false), "越界 (5,5) 不可放");
        ok(g.place(bolt, 5, 4, false), "右下角放 1x1");
        ok(g.at(5, 4).equals("l_bolts"), "右下角是螺栓");
        ok(g.usedCells() == 8 + 10 + 1, "占用格数 19，实为 " + g.usedCells());
        ok(g.remove(0, 0).equals("w_ak74n"), "取走 AK");
        ok(g.at(3, 1) == null, "AK 格已清空");
        ok(g.remove(5, 4).equals("l_bolts"), "取走螺栓");
        ok(g.isEmpty() == false, "还有 SVD");

        // 旋转：2x3 的燃料罐放进 3 宽的窄格
        ItemDef fuel = db.get("l_fuel");     // 2x3
        Grid narrow = new Grid(3, 3);
        ok(narrow.canPlace(fuel, 0, 0, false), "3x3 正好放下 2x3");
        Grid narrow2 = new Grid(3, 2);
        ok(narrow2.canPlace(fuel, 0, 0, true), "2 高格子里横放 3x2");
        ok(!narrow2.canPlace(fuel, 0, 0, false), "2 高格子里竖放不行");

        // 找不到位置
        Grid full = new Grid(2, 2);
        full.place(db.get("l_bolts"), 0, 0, false);
        full.place(db.get("l_bolts"), 1, 0, false);
        full.place(db.get("l_bolts"), 0, 1, false);
        full.place(db.get("l_bolts"), 1, 1, false);
        ok(full.findSpot(db.get("l_gpu")) == null, "满包找不到 2x1 位置");

        System.out.println("检查 " + checks + " 项，失败 " + fails + " 项");
        if (fails > 0) System.exit(1);
        System.out.println("全部通过");
    }
}
