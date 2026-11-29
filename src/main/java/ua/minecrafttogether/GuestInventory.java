package ua.minecrafttogether;

import java.util.List;

/** Immutable storage projection: normal hotbar indices 0-8, backpack 9-35. */
final class GuestInventory {
    record Snapshot(List<Integer> counts){
        Snapshot{
            counts=List.copyOf(counts);
            if(counts.size()!=36||counts.stream().anyMatch(n->n<0||n>999))throw new IllegalArgumentException("Inventory snapshot");
        }
        int count(int slot){return counts.get(slot);}
    }
    static final class Menu {
        final int state;final long revision;
        private final java.util.List<net.minecraft.world.item.ItemStack> slots;
        private final net.minecraft.world.item.ItemStack carried;
        Menu(int state,long revision,java.util.List<net.minecraft.world.item.ItemStack> slots,net.minecraft.world.item.ItemStack carried){if(slots.size()!=46)throw new IllegalArgumentException("InventoryMenu slots");this.state=state;this.revision=revision;this.slots=slots.stream().map(net.minecraft.world.item.ItemStack::copy).toList();this.carried=carried.copy();}
        net.minecraft.world.item.ItemStack item(int i){return slots.get(i).copy();}
        net.minecraft.world.item.ItemStack carried(){return carried.copy();}
    }
    static int navigateMenu(int cursor,int dx,int dy){if(cursor<0||cursor>=46)throw new IllegalArgumentException("Inventory cursor");return Math.floorMod(cursor+(dx!=0?dx:dy*9),46);}
    record Panel(Snapshot inventory,int cursor){
        Panel{if(inventory==null||cursor<0||cursor>=46)throw new IllegalArgumentException("Panel");}
    }
    static int navigate(int cursor,int dx,int dy){
        if(cursor<9||cursor>=36)throw new IllegalArgumentException("Cursor");
        int index=cursor-9;
        return 9+Math.floorMod(index/9+dy,3)*9+Math.floorMod(index%9+dx,9);
    }
    static int inventoryIndex(int menuSlot){
        return menuSlot>=9&&menuSlot<=35?menuSlot:menuSlot>=36&&menuSlot<=44?menuSlot-36:-1;
    }
}
