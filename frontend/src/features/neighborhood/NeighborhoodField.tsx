import { useState } from "react";
import { catalogApi, type Neighborhood } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import NeighborhoodSelect from "./NeighborhoodSelect";

/** The neighborhood of a post. A new post starts with the member's own; pass the saved one, or null, for an edit. */
export function usePostNeighborhood(saved?: string | null) {
  const { member } = useAuth();
  const [chosen, setChosen] = useState<string | null>(null);
  return [chosen ?? (saved === undefined ? member?.neighborhoodId : saved) ?? "", setChosen] as const;
}

export function useNeighborhoods() {
  return useAbortableRequest<Neighborhood[]>((signal) => catalogApi.neighborhoods(signal), []);
}

/** Left out while the list cannot be loaded, because a post does not need a neighborhood. */
export default function NeighborhoodField({ value, onChange }: { value: string; onChange: (id: string) => void }) {
  const { data } = useNeighborhoods();
  return data?.length ? <NeighborhoodSelect label="동네" neighborhoods={data} value={value} onChange={onChange} /> : null;
}
