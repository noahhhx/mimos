/** An ingredient amount for another number of servings; an unmeasured line ("to taste") stays unmeasured. */
export function scaleQuantity(quantity: number | null | undefined, factor: number): number | null | undefined {
  return quantity == null ? quantity : quantity * factor;
}
