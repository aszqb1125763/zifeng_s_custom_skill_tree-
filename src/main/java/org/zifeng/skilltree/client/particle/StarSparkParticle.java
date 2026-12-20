package org.zifeng.skilltree.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SimpleAnimatedParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * 星芒粒子：围绕星门/星能信标光柱漂浮的银白/青白小星点。
 * 使用四帧图集自动闪烁，客户端本地更新，不经过服务端逐帧同步。
 */
public class StarSparkParticle extends SimpleAnimatedParticle {
    private static final int[] COLORS = {0xF2F8FF, 0xCFEBFF, 0xA8DCFF};
    private static final int[] FADES = {0xBFE4FF, 0x8ECFFF, 0x78BFFF};

    protected StarSparkParticle(ClientLevel level, double x, double y, double z,
                                double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z, sprites, 0.0F);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.hasPhysics = false;
        this.lifetime = 16 + this.random.nextInt(18);
        this.quadSize = 0.075F + this.random.nextFloat() * 0.055F;
        this.friction = 0.96F;
        this.roll = this.oRoll = this.random.nextFloat() * (float) Math.PI * 2.0F;
        int variant = this.random.nextInt(COLORS.length);
        this.setColor(COLORS[variant]);
        this.setFadeColor(FADES[variant]);
        this.pickSprite(sprites);
    }

    @Override
    public net.minecraft.client.particle.ParticleRenderType getRenderType() {
        return net.minecraft.client.particle.ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new StarSparkParticle(level, x, y, z, vx, vy, vz, this.sprites);
        }
    }
}
