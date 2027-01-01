package com.oliver.erydon.client.model;

/** Marks multipart models before Minecraft discards the blockstate ID at bake time. */
public interface ErydonMultipart {
    void erydon$enableBakeReuse();
}
