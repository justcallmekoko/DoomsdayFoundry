package ashfall.mixin;

import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface Shape {
    @Invoker("setBrightnessOverride") void ashfallLight(net.minecraft.util.Brightness light);
    @Invoker("setTransformation") void ashfallShape(Transformation value);
    @Invoker("setPosRotInterpolationDuration") void ashfallSmooth(int ticks);
    @Invoker("setViewRange") void ashfallRange(float distance);
}
