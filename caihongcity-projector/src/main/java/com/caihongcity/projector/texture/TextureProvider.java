package com.caihongcity.projector.texture;

import com.caihongcity.projector.renderer.SlideRenderType;

import javax.annotation.Nonnull;

public interface TextureProvider extends AutoCloseable {
    int MAX_TEXTURE_SIZE = 4096;

    @Nonnull
    SlideRenderType updateAndGet(long tick, float partialTick);

    int getWidth();

    int getHeight();

    @Override
    void close();
}