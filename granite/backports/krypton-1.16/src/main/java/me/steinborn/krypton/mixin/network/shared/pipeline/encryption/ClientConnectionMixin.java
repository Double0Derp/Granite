package me.steinborn.krypton.mixin.network.shared.pipeline.encryption;

import com.velocitypowered.natives.encryption.VelocityCipher;
import com.velocitypowered.natives.util.Natives;
import io.netty.channel.Channel;
import me.steinborn.krypton.mod.shared.network.pipeline.MinecraftCipherDecoder;
import me.steinborn.krypton.mod.shared.network.pipeline.MinecraftCipherEncoder;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;

/**
 * Granite: up to Minecraft 1.16.3 the login hands the key itself to the connection, so Krypton's ciphers can go in right here. (From
 * 1.16.4 it hands over two ready ciphers, which is the only form that Krypton 0.1.2 knows; on older versions it kept players out.)
 */
@Mixin(ClientConnection.class)
public class ClientConnectionMixin {
    @Shadow private boolean encrypted;
    @Shadow private Channel channel;

    @Inject(method = "setupEncryption", at = @At("HEAD"), cancellable = true)
    private void setupVelocityEncryption(SecretKey key, CallbackInfo ci) throws GeneralSecurityException {
        VelocityCipher decryption = Natives.cipher.get().forDecryption(key);
        VelocityCipher encryption = Natives.cipher.get().forEncryption(key);

        this.encrypted = true;
        this.channel.pipeline().addBefore("splitter", "decrypt", new MinecraftCipherDecoder(decryption));
        this.channel.pipeline().addBefore("prepender", "encrypt", new MinecraftCipherEncoder(encryption));
        ci.cancel();
    }
}
