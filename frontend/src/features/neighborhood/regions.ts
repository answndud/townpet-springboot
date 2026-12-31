import type { Neighborhood } from "../../api/client";

/** "서울 마포구" belongs to "서울"; a name of one word, such as "세종시", stands for itself. */
export function regionOf(neighborhood: Neighborhood) {
  return neighborhood.name.split(" ")[0];
}

/** Keeps the order of the list, which the server sorts by name. */
export function regionsOf(neighborhoods: Neighborhood[]) {
  return [...new Set(neighborhoods.map(regionOf))];
}
