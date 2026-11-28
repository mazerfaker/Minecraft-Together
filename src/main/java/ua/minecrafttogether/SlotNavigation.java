package ua.minecrafttogether;
import java.util.List;

/** Select a discrete inventory cell, never a free-moving pointer. */
final class SlotNavigation {
    record Cell(int index,int x,int y) {}
    static int move(List<Cell> cells,int selected,int dx,int dy){
        if(cells.isEmpty())return -1;
        Cell from=null;
        for(var cell:cells)if(cell.index()==selected){from=cell;break;}
        if(from==null)return cells.getFirst().index();
        if(Math.abs(dx)+Math.abs(dy)!=1)return selected;
        long best=Long.MAX_VALUE;int result=selected;
        for(var cell:cells){
            long x=(long)cell.x()-from.x(),y=(long)cell.y()-from.y();
            long along=x*dx+y*dy,across=Math.abs(x*dy-y*dx);
            if(along<=0)continue;
            long score=along*along+across*across*4;
            if(score<best){best=score;result=cell.index();}
        }
        return result;
    }
}
