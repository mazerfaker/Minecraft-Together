package ua.minecrafttogether;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;

/** Immutable authoritative container snapshot; no live server/client menu crosses threads. */
final class GuestChest {
    static int rows(MenuType<?> type){
        if(type==MenuType.GENERIC_9x1)return 1;if(type==MenuType.GENERIC_9x2)return 2;
        if(type==MenuType.GENERIC_9x3)return 3;if(type==MenuType.GENERIC_9x4)return 4;
        if(type==MenuType.GENERIC_9x5)return 5;if(type==MenuType.GENERIC_9x6)return 6;return 0;
    }
    static final class Snapshot {
        final int id,rows,state;final long revision;final Component title;
        private final List<ItemStack> items;private final ItemStack carried;
        Snapshot(int id,int rows,int state,long revision,Component title,List<ItemStack> items,ItemStack carried){
            if(id<=0||rows<1||rows>6||items.size()!=rows*9+36)throw new IllegalArgumentException("Chest snapshot");
            this.id=id;this.rows=rows;this.state=state;this.revision=revision;this.title=title.copy();
            this.items=items.stream().map(ItemStack::copy).toList();this.carried=carried.copy();
        }
        List<ItemStack> copies(){return items.stream().map(ItemStack::copy).toList();}
        ItemStack carried(){return carried.copy();}
        ItemStack item(int slot){return items.get(slot).copy();}
    }
    record Panel(Snapshot snapshot,int cursor){}
    static int navigate(int cursor,int dx,int dy,int rows){return Math.floorMod(cursor/9+dy,rows)*9+Math.floorMod(cursor%9+dx,9);}
}
