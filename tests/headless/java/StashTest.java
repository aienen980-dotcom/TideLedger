import com.tideledger.mobile.game.economy.*;
import com.tideledger.mobile.game.items.*;
import com.tideledger.mobile.game.inventory.Grid;
import java.nio.file.*;
import java.util.*;

public class StashTest {
    static int checks, fails;
    static void ok(boolean c, String m) { checks++; if (!c) { fails++; System.out.println("FAIL " + m); } }
    static String read(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }

    public static void main(String[] a) throws Exception {
        ItemDb db = ItemDb.load(read("data/guns.json"), read("data/ammo.json"),
                read("data/armor.json"), read("data/loot.json"));
        Stash s = new Stash();
        s.money = 5000;
        ok(s.add(db.get("w_ak74n")), "AK 入仓");
        ok(s.add(db.get("l_gpu")), "显卡入仓");
        Grid.Placement gpu = null;
        for (Grid.Placement pl : s.grid.placements()) if (pl.id.equals("l_gpu")) gpu = pl;
        ok(gpu != null, "显卡已入仓");
        ok(s.sell(db.get("l_gpu"), gpu.x, gpu.y) == 42000, "卖显卡得 42000");
        ok(s.money == 47000, "资金 47000 实为 " + s.money);
        ok(s.buy(db.get("ar_6b23"), 26000), "买 6B23");
        ok(!s.buy(db.get("ar_slick"), 680000), "钱不够买 Slick");
        ok(s.money == 21000, "资金 21000 实为 " + s.money);
        s.raids = 3; s.extracts = 2; s.deaths = 1;

        // 旋转物品存档往返
        ItemDef fuel = db.get("l_fuel");
        Stash r = new Stash();
        ok(r.grid.place(fuel, 7, 0, true), "燃料罐横放");
        String enc = SaveStore.encode(r);
        List<String> warn = new ArrayList<>();
        Stash back = SaveStore.decode(enc, db, warn);
        ok(warn.isEmpty(), "解码无警告 " + warn);
        ok(back.grid.placements().size() == 1, "恢复一件物品");
        ok(back.grid.placements().get(0).rot, "朝向保持横放");
        ok(back.grid.at(7, 0).equals("l_fuel"), "恢复后 (7,0) 是燃料");

        // 主仓库往返
        String json = SaveStore.encode(s);
        List<String> w2 = new ArrayList<>();
        Stash s2 = SaveStore.decode(json, db, w2);
        ok(w2.isEmpty(), "主仓库解码无警告 " + w2);
        ok(s2.money == 21000 && s2.raids == 3 && s2.extracts == 2 && s2.deaths == 1, "计数恢复");
        ok(s2.grid.placements().size() == s.grid.placements().size(), "物品数量一致");
        ok(SaveStore.encode(s2).equals(json), "二次编码完全一致（不漂移）");

        // 原子 IO：写临时再改名
        final StringBuilder store = new StringBuilder();
        final List<String> ops = new ArrayList<>();
        SaveStore.Io io = new SaveStore.Io() {
            public String read(String n) { ops.add("read " + n); return store.toString(); }
            public void writeAtomic(String n, String c) { ops.add("write " + n); store.setLength(0); store.append(c); }
        };
        SaveStore.save(io, "stash.json", s2);
        Stash s3 = SaveStore.load(io, "stash.json", db, new ArrayList<>());
        ok(SaveStore.encode(s3).equals(json), "落盘再读回完全一致");

        // 坏档容错
        List<String> w3 = new ArrayList<>();
        Stash s4 = SaveStore.decode("{\"schema\":99,\"money\":-5,\"items\":[{\"id\":\"不存在\",\"x\":0,\"y\":0,\"rot\":false}]}", db, w3);
        ok(s4.money == -5, "负数资金按原样读入，交给上层校验");
        ok(!w3.isEmpty(), "坏档产生警告");

        System.out.println("检查 " + checks + " 项，失败 " + fails + " 项");
        if (fails > 0) System.exit(1);
        System.out.println("全部通过");
    }
}
