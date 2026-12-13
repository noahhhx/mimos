"use client";

import { useEffect, useState } from "react";

import { getRecipePicture, type RecipeDetail } from "@mimos/api-client";

import { apiClient } from "@/lib/api";

/** Fetches a picture's image; the signed-in app and a share link each have their own (ADR-0037). */
export type PictureLoader = (recipeId: string, pictureId: string, signal: AbortSignal) => Promise<Blob | undefined>;

const loadOwnPicture: PictureLoader = async (recipeId, pictureId, signal) => {
  const result = await getRecipePicture({ client: apiClient, path: { recipeId, pictureId }, parseAs: "blob", signal });
  return result.data instanceof Blob ? result.data : undefined;
};

/**
 * The recipe's pictures, one row at one height, scrolling sideways in its
 * own box (ADR-0023). A recipe without pictures, every library recipe
 * among them, renders nothing and fetches nothing.
 */
export function RecipePictures({ recipe, load = loadOwnPicture }: { recipe: RecipeDetail; load?: PictureLoader }) {
  if (recipe.pictures.length === 0) {
    return null;
  }
  return (
    // biome-ignore lint/a11y/noNoninteractiveTabindex: the row scrolls sideways in its own box, so it takes focus for keyboard scrolling (it has a focus-visible style).
    <ul className="picture-row" aria-label="Pictures" tabIndex={0}>
      {recipe.pictures.map((picture, index) => (
        <li className="picture" key={picture.id}>
          <RecipePictureImage
            recipeId={recipe.id}
            pictureId={picture.id}
            load={load}
            alt={`${recipe.title}, picture ${index + 1} of ${recipe.pictures.length}`}
          />
        </li>
      ))}
    </ul>
  );
}

/**
 * A saved picture's image. It needs the bearer token, so it is fetched
 * through the API client rather than by an <img src>; the browser caches
 * it for a year, since a picture never changes.
 */
export function RecipePictureImage({
  recipeId,
  pictureId,
  alt,
  load = loadOwnPicture,
}: {
  recipeId: string;
  pictureId: string;
  alt: string;
  load?: PictureLoader;
}) {
  const [blob, setBlob] = useState<Blob>();
  useEffect(() => {
    const controller = new AbortController();
    load(recipeId, pictureId, controller.signal)
      .then((image) => {
        if (image) {
          setBlob(image);
        }
      })
      .catch(() => {
        // Aborted on unmount, or the network failed: the frame stays empty.
      });
    return () => controller.abort();
  }, [recipeId, pictureId, load]);
  return blob ? <BlobImage blob={blob} alt={alt} /> : null;
}

/**
 * An <img> for a Blob. The one place that makes image object URLs: each
 * lives exactly as long as this component shows its Blob. Once decoded it
 * fades in from a light blur, instead of popping into its frame (ADR-0040).
 */
export function BlobImage({ blob, alt }: { blob: Blob; alt: string }) {
  const [url, setUrl] = useState<string>();
  const [loaded, setLoaded] = useState<string>();
  useEffect(() => {
    const next = URL.createObjectURL(blob);
    setUrl(next);
    return () => URL.revokeObjectURL(next);
  }, [blob]);
  // biome-ignore lint/performance/noImgElement: the source is a blob: object URL, which next/image cannot load or optimize.
  return url ? (
    <img
      className="fade-in"
      src={url}
      alt={alt}
      data-loading={loaded === url ? undefined : ""}
      onLoad={() => setLoaded(url)}
    />
  ) : null;
}
