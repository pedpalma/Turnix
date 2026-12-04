import {
  queryOptions,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { refreshMonths } from "@/lib/months";

type Person = { employeeId: number; name: string };

export type OnCallTurn = Person & {
  /** Segunda-feira da próxima semana da pessoa. */
  nextWeek: string;
};

export type OnCallRotation = {
  /** Segunda-feira em que uma mudança feita agora passa a valer. */
  changesFrom: string;
  /** A começar por quem fica na próxima semana. */
  turns: OnCallTurn[];
  available: Person[];
};

export const onCallQuery = queryOptions({
  queryKey: ["on-call"],
  queryFn: ({ signal }) => api<OnCallRotation>("/on-call/rotation", { signal }),
});

export function useOnCallRotation() {
  return useQuery(onCallQuery);
}

export function useChangeOnCallRotation() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (order: { seenEmployeeIds: number[]; employeeIds: number[] }) =>
      api<OnCallRotation>("/on-call/rotation", {
        method: "PUT",
        body: order,
      }),
    onSuccess: async (rotation) => {
      // Uma consulta iniciada antes traria a ordem antiga.
      await client.cancelQueries(onCallQuery);
      client.setQueryData(onCallQuery.queryKey, rotation);
      notify("Ordem do plantão salva.");
    },
    onError: () => client.invalidateQueries(onCallQuery),
    onSettled: () => void refreshMonths(client),
  });
}
