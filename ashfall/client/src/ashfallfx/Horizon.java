package ashfallfx;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.lang.reflect.*;
import java.nio.ByteBuffer;
import org.joml.Matrix4f;

// Borrow the depth view only for the frame in which DH composited it.
// No optional classes are linked by the normal client or the build.
public final class Horizon {
    private static final Matrix4f inverse=new Matrix4f();
    private static GpuTextureView depth;
    private static float range,clear;
    private static boolean disabled,reported;
    private static Field wrapper,matrix,definition;
    private static Method texture,convert,direction,interval;

    public static void reset(){depth=null;}
    public static GpuTextureView view(){return depth;}

    public static void capture(Object renderer,Object params){
        if(disabled)return;
        try {
            if(texture==null){
                wrapper=renderer.getClass().getField("dhDepthTextureWrapper");
                matrix=params.getClass().getField("dhInverseMvmProjectionMatrix");
                definition=params.getClass().getField("renderDefinition");
                direction=definition.getType().getMethod("getDepthDirection");
                interval=definition.getType().getMethod("getDepthRange");
                convert=Class.forName("com.seibel.distanthorizons.core.util.math.DhMat4f")
                    .getMethod("createJomlMatrix",matrix.getType());
                texture=wrapper.getType().getMethod("getTextureView");
            }
            var def=definition.get(params);
            var image=wrapper.get(renderer);
            depth=null;
            if(def==null||image==null)return;
            inverse.set((Matrix4f)convert.invoke(null,matrix.get(params)));
            clear=((Enum<?>)direction.invoke(def)).name().equals("REVERSE_Z")?0:1;
            range=((Enum<?>)interval.invoke(def)).name().equals("ZERO_TO_POS_ONE")?1:2;
            if(inverse.isFinite())depth=(GpuTextureView)texture.invoke(image);
        } catch(ReflectiveOperationException|LinkageError|RuntimeException e){
            depth=null;
            disabled=true;
            System.err.println("Distant depth unavailable. Using local terrain. "+e);
        }
    }
    static void write(ByteBuffer out){
        if(depth!=null&&!reported&&Boolean.getBoolean("ashfall.test")){
            System.out.println("FX HORIZON range="+range+" clear="+clear);
            reported=true;
        }
        inverse.get(out.position(),out);
        out.position(out.position()+64);
        out.putFloat(depth==null?0:range).putFloat(clear).putLong(0);
    }
}
