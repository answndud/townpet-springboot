type Point = { latitude: number; longitude: number };

// Names for older posts, which have a point but no neighborhood.
const AREAS = [
  { label: "마포·서대문", latitude: 37.555, longitude: 126.915 },
  { label: "성동·광진", latitude: 37.545, longitude: 127.045 },
  { label: "송파·강동", latitude: 37.515, longitude: 127.10 },
  { label: "용산·중구", latitude: 37.54, longitude: 126.98 },
  { label: "강남·서초", latitude: 37.49, longitude: 127.03 },
] as const;

// Approximate centres of the dongs that a person can name on top of the city or district.
export const DONGS: ReadonlyArray<Point & { district: string; label: string }> = [
  { district: "서울 마포구", label: "합정동", latitude: 37.5496, longitude: 126.9139 },
  { district: "서울 마포구", label: "서교동", latitude: 37.5553, longitude: 126.9200 },
  { district: "서울 마포구", label: "망원동", latitude: 37.5560, longitude: 126.9050 },
  { district: "서울 마포구", label: "연남동", latitude: 37.5630, longitude: 126.9230 },
  { district: "서울 마포구", label: "성산동", latitude: 37.5640, longitude: 126.9100 },
  { district: "서울 마포구", label: "상암동", latitude: 37.5780, longitude: 126.8930 },
  { district: "서울 마포구", label: "공덕동", latitude: 37.5450, longitude: 126.9520 },
  { district: "서울 서대문구", label: "연희동", latitude: 37.5710, longitude: 126.9330 },
  { district: "서울 서대문구", label: "신촌동", latitude: 37.5610, longitude: 126.9400 },
  { district: "서울 서대문구", label: "홍제동", latitude: 37.5870, longitude: 126.9440 },
  { district: "서울 성동구", label: "성수동", latitude: 37.5430, longitude: 127.0540 },
  { district: "서울 성동구", label: "왕십리", latitude: 37.5640, longitude: 127.0290 },
  { district: "서울 성동구", label: "옥수동", latitude: 37.5420, longitude: 127.0170 },
  { district: "서울 광진구", label: "화양동", latitude: 37.5460, longitude: 127.0710 },
  { district: "서울 광진구", label: "자양동", latitude: 37.5340, longitude: 127.0750 },
  { district: "서울 광진구", label: "구의동", latitude: 37.5430, longitude: 127.0860 },
  { district: "서울 송파구", label: "잠실동", latitude: 37.5110, longitude: 127.0860 },
  { district: "서울 송파구", label: "석촌동", latitude: 37.5030, longitude: 127.1040 },
  { district: "서울 송파구", label: "방이동", latitude: 37.5130, longitude: 127.1170 },
  { district: "서울 송파구", label: "문정동", latitude: 37.4860, longitude: 127.1240 },
  { district: "서울 강동구", label: "천호동", latitude: 37.5430, longitude: 127.1270 },
  { district: "서울 강동구", label: "길동", latitude: 37.5390, longitude: 127.1420 },
  { district: "서울 용산구", label: "이태원동", latitude: 37.5400, longitude: 126.9920 },
  { district: "서울 용산구", label: "한남동", latitude: 37.5360, longitude: 127.0050 },
  { district: "서울 용산구", label: "이촌동", latitude: 37.5200, longitude: 126.9720 },
  { district: "서울 용산구", label: "후암동", latitude: 37.5500, longitude: 126.9770 },
  { district: "서울 중구", label: "신당동", latitude: 37.5590, longitude: 127.0140 },
  { district: "서울 강남구", label: "역삼동", latitude: 37.4990, longitude: 127.0370 },
  { district: "서울 강남구", label: "삼성동", latitude: 37.5120, longitude: 127.0570 },
  { district: "서울 강남구", label: "논현동", latitude: 37.5120, longitude: 127.0300 },
  { district: "서울 강남구", label: "대치동", latitude: 37.4970, longitude: 127.0610 },
  { district: "서울 서초구", label: "서초동", latitude: 37.4900, longitude: 127.0190 },
  { district: "서울 서초구", label: "반포동", latitude: 37.5030, longitude: 127.0040 },
  { district: "서울 서초구", label: "양재동", latitude: 37.4720, longitude: 127.0390 },
];

function kilometres(a: Point, b: Point) {
  return Math.hypot((a.latitude - b.latitude) * 111, (a.longitude - b.longitude) * 88);
}

function byDistance<T extends Point>(places: readonly T[], point: Point) {
  return places.map((place) => ({ place, distance: kilometres(place, point) })).sort((a, b) => a.distance - b.distance);
}

/** The dongs worth offering first for a sighting: close to the post's point, or else in its district. */
export function dongsAround({ approximateLocation: point, neighborhoodName }: Located) {
  if (!point) return DONGS.filter((dong) => dong.district === neighborhoodName);
  return byDistance(DONGS, point).filter(({ distance }) => distance <= 5).slice(0, 5).map(({ place }) => place);
}

type Located = { approximateLocation: Point | null; neighborhoodName?: string | null };

/** Says no more than is known: a post that names only a district shows the district. */
export function placeName({ approximateLocation: point, neighborhoodName }: Located) {
  if (!point) return neighborhoodName ?? "위치 모름";
  const [dong] = byDistance(DONGS, point);
  if (dong.distance <= 1.2) return `${dong.place.label} 근처`;
  if (neighborhoodName) return neighborhoodName;
  const [area] = byDistance(AREAS, point);
  return area.distance <= 7 ? `${area.place.label} 인근` : "근사 위치 공개";
}
