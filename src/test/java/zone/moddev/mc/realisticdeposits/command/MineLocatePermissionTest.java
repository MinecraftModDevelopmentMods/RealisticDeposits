package zone.moddev.mc.realisticdeposits.command;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.command.*;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.*;
import net.minecraft.util.text.*;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

class MineLocatePermissionTest {
    static final class Sender implements ICommandSender {
        final int level;int messages;
        Sender(int level){this.level=level;}
        public String getName(){return "test";}
        public ITextComponent getDisplayName(){return new TextComponentString("test");}
        public void sendMessage(ITextComponent text){messages++;}
        public boolean canUseCommand(int required,String name){return level>=required;}
        public BlockPos getPosition(){throw new AssertionError("Unexpected world access");}
        public Vec3d getPositionVector(){throw new AssertionError("Unexpected world access");}
        public World getEntityWorld(){throw new AssertionError("Unexpected world access");}
        public Entity getCommandSenderEntity(){return null;}
        public boolean sendCommandFeedback(){return true;}
        public void setCommandStat(CommandResultStats.Type type,int value){}
        public MinecraftServer getServer(){return null;}
    }
    @Test void permissionIsCheckedBeforeReadingWorldDataEvenForCancel(){
        Sender sender=new Sender(0);
        assertThrows(CommandException.class,()->MineLocateCommand.execute(null,sender,new String[]{"locate"}));
        assertThrows(CommandException.class,()->MineLocateCommand.execute(null,sender,new String[]{"locate","cancel"}));
        assertEquals(0,sender.messages);
    }
    @Test void invalidRadiiAndSyntaxFailBeforeAccessingTheWorld(){
        Sender sender=new Sender(2);
        for(String radius:new String[]{"0","-1","32769","9999999999999","nope"})
            assertThrows(CommandException.class,()->MineLocateCommand.execute(null,sender,new String[]{"locate","iron",radius}));
        assertThrows(CommandException.class,()->MineLocateCommand.execute(null,sender,new String[]{"locate","iron","10","extra"}));
        assertFalse(MineLocateCommand.running(sender));
    }
    @Test void cancellationWithoutAJobIsReadOnlyAndDoesNotNeedAWorld() throws Exception {
        MineLocateCommand.clear();Sender sender=new Sender(2);
        MineLocateCommand.execute(null,sender,new String[]{"locate","cancel"});assertEquals(1,sender.messages);
    }
}
