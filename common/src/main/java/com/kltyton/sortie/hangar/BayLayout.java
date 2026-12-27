package com.kltyton.sortie.hangar;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/** One editable parking spot at the center of a rectangular, odd-sized bay.
 * Only the placement instructions cross the wire. No client entity or NBT. */
public record BayLayout(BlockPos offset, Direction facing, int width, int height, int length) {
    public BlockPos first() {
        return offset.relative(facing.getCounterClockWise(),width/2).relative(facing.getOpposite(),length/2);
    }
    public BlockPos last() {
        return offset.relative(facing.getClockWise(),width/2).relative(facing,length/2).above(height-1);
    }
    public AABB box(BlockPos base) {
        return new AABB(base.offset(first())).minmax(new AABB(base.offset(last())));
    }
    public Berth berth() {
        var spot=new Berth(offset,facing);
        spot.route.add(offset.relative(facing,length/2+4));
        return spot;
    }
    public Action action(BlockPos base,long revision,int bay) {
        int position=(offset.getX()&255)|((offset.getY()&255)<<8)|((offset.getZ()&255)<<16);
        int size=width|(height<<8)|(length<<16)|(facing.get2DDataValue()<<24);
        return new Action(base,revision,Action.LAYOUT,bay,position,size);
    }
    static BayLayout decode(Action action) {
        int p=action.b(),s=action.c();
        return new BayLayout(new BlockPos((byte)p,(byte)(p>>8),(byte)(p>>16)),
                Direction.from2DDataValue(s>>>24&3),s&255,s>>8&255,s>>16&255);
    }
    static boolean validWire(Action action) {
        return (action.b()>>>24)==0&&(action.c()>>>26)==0;
    }
    public boolean fits() {
        return width>=3&&width<=49&&(width&1)==1&&length>=3&&length<=55&&(length&1)==1
                &&height>=3&&height<=28&&Math.abs(offset.getY())<=16
                &&first().closerThan(BlockPos.ZERO,64)&&last().closerThan(BlockPos.ZERO,64)
                &&berth().route.get(0).closerThan(BlockPos.ZERO,64);
    }
}
