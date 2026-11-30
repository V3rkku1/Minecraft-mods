package dev.keyshare.mixin;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(KeyBinding.class)
public interface KeyBindingAccessor {
    @Accessor("KEYS_BY_ID") static Map<String, KeyBinding> keyshare$all() { throw new AssertionError(); }
    @Accessor("boundKey") InputUtil.Key keyshare$key();
    @Accessor("timesPressed") int keyshare$times();
    @Accessor("timesPressed") void keyshare$setTimes(int n);
}
