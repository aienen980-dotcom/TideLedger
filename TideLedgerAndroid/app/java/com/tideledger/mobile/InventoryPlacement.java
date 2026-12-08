package com.tideledger.mobile;

final class InventoryPlacement {
    private static final int FIRST=Snapshot.ITEM_BASE, STRIDE=Snapshot.ITEM_STRIDE;

    static int find(float[] frame,int id,int group){
        if(id!=0) for(int n=0;n<(int)frame[Snapshot.ITEM_COUNT];n++){
            int o=FIRST+n*STRIDE;
            if((int)frame[o]==id && (int)frame[o+3]==group)return o;
        }
        return -1;
    }
    static int hit(float[] frame,int group,float x,float y){
        for(int n=0;n<(int)frame[Snapshot.ITEM_COUNT];n++){
            int o=FIRST+n*STRIDE;
            if((int)frame[o+3]!=group)continue;
            if(x>=frame[o+4]&&x<frame[o+4]+frame[o+6]&&y>=frame[o+5]&&y<frame[o+5]+frame[o+7])return o;
        }
        return -1;
    }
    static boolean rotated(float[] frame,int item){return (((int)frame[item+8])&2)!=0;}
    static boolean loaned(float[] frame,int item){return (((int)frame[item+8])&1)!=0;}

    static Drop preview(float[] frame,int item,int grid,int cols,int rows,float fingerX,float fingerY,
                        float gripX,float gripY,boolean rotate,boolean dragging){
        boolean turn=rotate!=rotated(frame,item);
        int width=(int)frame[item+(turn?7:6)],height=(int)frame[item+(turn?6:7)];
        float x=fingerX-(turn?frame[item+7]-gripY:gripX);
        float y=fingerY-(turn?gripX:gripY);
        int column=(int)Math.floor(dragging?x:fingerX),row=(int)Math.floor(dragging?y:fingerY);
        if(dragging){
            // Preserve the finger's grab point across different cell sizes and snap to the nearest usable edge.
            column=Math.max(0,Math.min(column,cols-width));
            row=Math.max(0,Math.min(row,rows-height));
        }
        boolean fits=column>=0&&row>=0&&column+width<=cols&&row+height<=rows;
        for(int n=0;fits&&n<(int)frame[Snapshot.ITEM_COUNT];n++){
            int o=FIRST+n*STRIDE;
            if(o==item || (int)frame[o+3]!=grid) continue;
            fits=column>=frame[o+4]+frame[o+6] || column+width<=frame[o+4] ||
                    row>=frame[o+5]+frame[o+7] || row+height<=frame[o+5];
        }
        return new Drop(column,row,width,height,fits);
    }

    static final class Drop {
        final int col,row,width,height;
        final boolean fits;
        Drop(int col,int row,int w,int h,boolean fits){
            this.col=col;this.row=row;width=w;height=h;this.fits=fits;
        }
        int cell(){return col|(row<<8);}
    }
    private InventoryPlacement(){}
}
