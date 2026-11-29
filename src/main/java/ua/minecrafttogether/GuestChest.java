package ua.minecrafttogether;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;

/** Immutable authoritative container snapshot; no live server/client menu crosses threads. */
final class GuestChest {
    static int rows(MenuType<?> type){
        if(type==MenuType.CRAFTING)return 0;
        if(type==MenuType.FURNACE)return 7;
        if(type==MenuType.GENERIC_9x1)return 1;if(type==MenuType.GENERIC_9x2)return 2;
        if(type==MenuType.GENERIC_9x3)return 3;if(type==MenuType.GENERIC_9x4)return 4;
        if(type==MenuType.GENERIC_9x5)return 5;if(type==MenuType.GENERIC_9x6)return 6;return -1;
    }
    static int menuSlots(int rows){return rows==0?10:rows==7?3:rows*9;}
    static final class Snapshot {
        final int id,rows,state;final long revision;final Component title;
        private final List<ItemStack> items;private final ItemStack carried;private final int[] data;
        Snapshot(int id,int rows,int state,long revision,Component title,List<ItemStack> items,ItemStack carried,int[] data){
            if(id<=0||rows<0||rows>7||items.size()!=menuSlots(rows)+36)throw new IllegalArgumentException("Chest snapshot");
            this.id=id;this.rows=rows;this.state=state;this.revision=revision;this.title=title.copy();
            this.items=items.stream().map(ItemStack::copy).toList();this.carried=carried.copy();this.data=data.clone();
        }
        boolean crafting(){return rows==0;}
        boolean furnace(){return rows==7;}
        int data(int index){return data[index];}
        List<ItemStack> copies(){return items.stream().map(ItemStack::copy).toList();}
        ItemStack carried(){return carried.copy();}
        ItemStack item(int slot){return items.get(slot).copy();}
    }
    record Panel(Snapshot snapshot,int cursor){}
    static int navigate(int cursor,int dx,int dy,int rows){
        int machine=menuSlots(rows),total=machine+36;
        if(cursor<0||cursor>=total)throw new IllegalArgumentException("Menu cursor");
        if(dx!=0)return Math.floorMod(cursor+dx,total);
        if(dy==0)return cursor;
        if(rows>=1&&rows<=6)return Math.floorMod(cursor+dy*9,total);
        if(cursor<machine){if(rows==0&&cursor>0){int next=cursor+dy*3;if(next>=1&&next<10)return next;}return dy>0?machine:total-9;}
        int next=cursor+dy*9;if(next<machine)return rows==0?1:0;if(next>=total)return 0;return next;
    }
}
