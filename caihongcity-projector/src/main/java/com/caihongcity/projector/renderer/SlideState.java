package com.caihongcity.projector.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import org.apache.commons.io.IOUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import com.caihongcity.projector.Slideshow;
import com.caihongcity.projector.cache.ImageCache;
import com.caihongcity.projector.slide.IconSlide;
import com.caihongcity.projector.slide.ImageSlide;
import com.caihongcity.projector.slide.Slide;
import com.caihongcity.projector.util.SlideLocation;
import com.caihongcity.projector.texture.AnimatedTextureProvider;
import com.caihongcity.projector.texture.GIFDecoder;
import com.caihongcity.projector.texture.StaticTextureProvider;
import com.caihongcity.projector.texture.TextureProvider;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

public final class SlideState {
    private static final Executor RENDER_EXECUTOR = r -> RenderSystem.recordRenderCall(r::run);
    private static final AtomicReference<ConcurrentHashMap<String, SlideState>> sCache;

    static {
        sCache = new AtomicReference<>(new ConcurrentHashMap<>());
    }

    private static int cleanerTimer = 0;
    private static long animationTick = 0L;

    private static final int RECYCLE_SECONDS = 120; // 2min
    private static final int RETRY_INTERVAL_SECONDS = 30; // 30s
    private static final int CLEANER_INTERVAL_SECONDS = 720; // 12min


    public static void tick(Minecraft minecraft) {
        if (!minecraft.isPaused()) {
            if (++animationTick % 20 == 0) {
                ConcurrentHashMap<String, SlideState> map = sCache.getAcquire();
                if (!map.isEmpty()) {
                    map.entrySet().removeIf(entry -> entry.getValue().update());
                }
                if (++cleanerTimer > CLEANER_INTERVAL_SECONDS) {
                    int n = ImageCache.getInstance().cleanResources();
                    if (n != 0) {
                        Slideshow.LOGGER.debug("Cleanup {} http cache image resources", n);
                    }
                    cleanerTimer = 0;
                }
            }
        }
    }

    public static void onPlayerLeft() {
        RenderSystem.recordRenderCall(() -> {
            ConcurrentHashMap<String, SlideState> map = sCache.getAndSet(new ConcurrentHashMap<>());
            map.values().forEach(s -> s.mSlide.close());
            Slideshow.LOGGER.debug("Release {} slide images", map.size());
            map.clear();
        });
    }

    public static long getAnimationTick() {
        return animationTick;
    }

    public static Slide getSlide(@Nonnull String location) {
        if (location.isEmpty()) {
            return null;
        }
        return sCache.getAcquire().computeIfAbsent(location, SlideState::new).getWithUpdate();
    }


    private Slide mSlide;
    private State mState;

    private int mCounter;

    private SlideState(String location) {
        SlideLocation.Kind kind = SlideLocation.classify(location);
        if (kind == SlideLocation.Kind.PACK) {
            ResourceLocation packId = SlideLocation.toPackLocation(location);
            beginLoad(packId == null ? new CompletableFuture<>() : CompletableFuture.supplyAsync(() -> readFromResourcePack(packId)));
            return;
        }
        URI uri = kind == SlideLocation.Kind.URL ? SlideLocation.toURI(location) : null;
        if (uri == null) {
            mSlide = Slide.failed();
            mState = State.FAILED;
            mCounter = RETRY_INTERVAL_SECONDS;
            return;
        }
        beginLoad(ImageCache.getInstance().getResource(uri, true));
    }

    /** 统一的加载流程：远程链接与资源包只是在拿到字节之前不同，之后完全共用一套解码/上传纹理。 */
    private void beginLoad(CompletableFuture<byte[]> data) {
        mSlide = Slide.loading();
        mState = State.LOADING;
        mCounter = RECYCLE_SECONDS;
        data.thenCompose(SlideState::createTexture)
                .thenAccept(textureProvider -> {
                    if (mState == State.LOADING) {
                        mSlide = Slide.make(textureProvider);
                        mState = State.LOADED;
                    } else {
                        // timeout
                        textureProvider.close();
                    }
                }).exceptionally(e -> {
                    RenderSystem.recordRenderCall(() -> {
                        if (mState == State.LOADING) {
                            mSlide = Slide.failed();
                            mState = State.FAILED;
                            mCounter = RETRY_INTERVAL_SECONDS;
                        }
                    });
                    return null;
                });
    }

    /**
     * 从已加载的资源包（含整合包自带、模组自带、服务器下发的资源包）读取图片字节。
     * 不走 HTTP，因此不依赖网络、也不进磁盘缓存；服务器资源包在客户端同样是资源包，
     * 所以「服主塞图、玩家直接看」这条路径是通的。
     */
    private static byte[] readFromResourcePack(ResourceLocation id) {
        try (InputStream input = Minecraft.getInstance().getResourceManager()
                .getResource(id)
                .orElseThrow(() -> new IOException("resource not found in loaded packs: " + id))
                .open()) {
            return IOUtils.toByteArray(input);
        } catch (IOException e) {
            throw new CompletionException(e);
        }
    }

    @Nonnull
    private Slide getWithUpdate() {
        if (mState != State.FAILED) {
            mCounter = RECYCLE_SECONDS;
        }
        return mSlide;
    }

    private boolean update() {
        if (--mCounter < 0) {
            RenderSystem.recordRenderCall(() -> {
                if (mState == State.LOADED) {
                    assert mSlide instanceof ImageSlide;
                    mSlide.close();
                } else if (mState == State.LOADING) {
                    assert mSlide == Slide.loading();
                    // timeout
                    mState = State.LOADED;
                } else {
                    assert mSlide instanceof IconSlide;
                    assert mState == State.FAILED;
                }
            });
            return true;
        }
        return false;
    }

    @Nonnull
    private static CompletableFuture<TextureProvider> createTexture(byte[] data) {
        return CompletableFuture.supplyAsync(GIFDecoder.checkMagic(data) ? () -> new AnimatedTextureProvider(data) : () -> new StaticTextureProvider(data), RENDER_EXECUTOR);
    }

    public enum State {
        FAILED, LOADING, NORMAL, LOADED;
    }
}