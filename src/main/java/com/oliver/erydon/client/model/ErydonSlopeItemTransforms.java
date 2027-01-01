package com.oliver.erydon.client.model;

import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.joml.Vector3f;

final class ErydonSlopeItemTransforms {
    private static final ItemTransform GROUND = transform(0.0F, 0.0F, 0.0F, 0.0F, 3.0F, 0.0F, 0.25F);
    private static final ItemTransform FIRST_PERSON_RIGHT_HAND = transform(0.0F, 45.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.8F);
    private static final ItemTransform FIRST_PERSON_LEFT_HAND = transform(0.0F, -135.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.8F);
    private static final ItemTransform THIRD_PERSON_RIGHT_HAND = transform(75.0F, 45.0F, 0.0F, 0.0F, 2.5F, 0.0F, 0.375F);
    private static final ItemTransform THIRD_PERSON_LEFT_HAND = transform(75.0F, -135.0F, 0.0F, 0.0F, 2.5F, 0.0F, 0.375F);

    private static final ItemTransforms STANDARD = create(transform(20.0F, -45.0F, 0.0F, 0.75F, 0.0F, 0.0F, 0.6F));
    private static final ItemTransforms SHALLOW_LOWER = create(transform(20.0F, -45.0F, 0.0F, 0.75F, 2.25F, 0.0F, 0.6F));
    private static final ItemTransforms SHALLOW_UPPER = create(transform(20.0F, -45.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.5F));
    private static final ItemTransforms STEEP_LOWER = create(transform(20.0F, -45.0F, 0.0F, 2.25F, -1.25F, 0.0F, 0.6F));
    private static final ItemTransforms STEEP_UPPER = create(transform(20.0F, -45.0F, 0.0F, 0.25F, 0.0F, 0.0F, 0.6F));
    private static final ItemTransforms VERTICAL = create(transform(20.0F, 23.5F, 0.0F, 1.75F, -0.5F, 0.0F, 0.6F));
    private static final ItemTransforms VERTICAL_SHALLOW_BROAD = create(transform(20.0F, -69.0F, 0.0F, 1.25F, -0.75F, 0.0F, 0.6F));
    private static final ItemTransforms VERTICAL_SHALLOW_NARROW = create(transform(20.0F, -55.0F, 0.0F, 3.0F, -1.25F, 0.0F, 0.6F));

    private ErydonSlopeItemTransforms() {
    }

    static ItemTransforms forFamily(ErydonSlopeModelClassifier.Family family, ItemTransforms fallback) {
        if (family == null) {
            return fallback == null ? ItemTransforms.NO_TRANSFORMS : fallback;
        }

        ItemTransforms transformation = switch (family) {
            case STANDARD -> STANDARD;
            case SHALLOW_LOWER -> SHALLOW_LOWER;
            case SHALLOW_UPPER -> SHALLOW_UPPER;
            case STEEP_LOWER -> STEEP_LOWER;
            case STEEP_UPPER -> STEEP_UPPER;
            case VERTICAL -> VERTICAL;
            case VERTICAL_SHALLOW_BROAD -> VERTICAL_SHALLOW_BROAD;
            case VERTICAL_SHALLOW_NARROW -> VERTICAL_SHALLOW_NARROW;
            case NONE -> fallback;
        };
        if (transformation == null) return ItemTransforms.NO_TRANSFORMS;
        if (fallback == null || transformation == fallback || fallback.moddedTransforms.isEmpty()) return transformation;
        return new ItemTransforms(transformation.thirdPersonLeftHand, transformation.thirdPersonRightHand,
                transformation.firstPersonLeftHand, transformation.firstPersonRightHand, transformation.head,
                transformation.gui, transformation.ground, transformation.fixed, fallback.moddedTransforms);
    }

    private static ItemTransforms create(ItemTransform guiAndFixed) {
        return new ItemTransforms(
                THIRD_PERSON_LEFT_HAND,
                THIRD_PERSON_RIGHT_HAND,
                FIRST_PERSON_LEFT_HAND,
                FIRST_PERSON_RIGHT_HAND,
                ItemTransform.NO_TRANSFORM,
                guiAndFixed,
                GROUND,
                guiAndFixed
        );
    }

    private static ItemTransform transform(float rotationX,
                                            float rotationY,
                                            float rotationZ,
                                            float translationX,
                                            float translationY,
                                            float translationZ,
                                            float scale) {
        return new ItemTransform(
                new Vector3f(rotationX, rotationY, rotationZ),
                new Vector3f(translationX / 16.0F, translationY / 16.0F, translationZ / 16.0F),
                new Vector3f(scale, scale, scale)
        );
    }
}
