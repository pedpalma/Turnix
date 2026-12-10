import { isRecentlyActive } from "@/lib/activity";

type Problem = {
  code: string;
  detail: string;
  errors?: Record<string, string>;
};

const unavailable: Problem = {
  code: "UNAVAILABLE",
  detail: "Não foi possível falar com o servidor. Tente de novo em instantes.",
};

/** Erro com mensagem pronta para mostrar e, em formulários, uma mensagem por campo. */
export class ApiError extends Error {
  readonly code: string;
  readonly fields: Record<string, string>;

  constructor(
    readonly status: number,
    problem: Problem,
  ) {
    super(problem.detail);
    this.name = "ApiError";
    this.code = problem.code;
    this.fields = problem.errors ?? {};
  }
}

type RequestOptions = {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  /** Vai como JSON, ou como formulário com arquivos se for um FormData. */
  body?: unknown;
  signal?: AbortSignal;
};

export async function api<T = void>(
  path: string,
  options: RequestOptions = {},
): Promise<T> {
  const response = await request(path, options);
  let text: string;
  try {
    text = await response.text();
  } catch {
    throw new ApiError(0, unavailable);
  }
  // Um proxy no caminho pode responder com HTML, por exemplo, com a API fora do ar.
  const data = parse(text);
  if (text && data === undefined) {
    throw new ApiError(response.status, unavailable);
  }
  return data as T;
}

/** Arquivo gerado pela API, com o nome que ela sugere. */
export async function apiFile(
  path: string,
  options: RequestOptions = {},
): Promise<{ blob: Blob; fileName: string }> {
  const response = await request(path, options);
  try {
    const disposition = response.headers.get("Content-Disposition") ?? "";
    const fileName = /filename="([^"]+)"/.exec(disposition)?.[1] ?? "arquivo";
    return { blob: await response.blob(), fileName };
  } catch {
    throw new ApiError(0, unavailable);
  }
}

/** Faz o pedido e transforma em ApiError qualquer resposta que não seja de sucesso. */
async function request(
  path: string,
  { method = "GET", body, signal }: RequestOptions,
): Promise<Response> {
  const isForm = body instanceof FormData;
  const headers: Record<string, string> = {};
  if (body !== undefined && !isForm) {
    headers["Content-Type"] = "application/json";
  }
  if (!isRecentlyActive()) {
    headers["X-Background-Request"] = "true";
  }
  let response: Response;
  try {
    response = await fetch(`/api/v1${path}`, {
      method,
      signal,
      cache: "no-store",
      headers,
      body:
        body === undefined || isForm
          ? (body as FormData | undefined)
          : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, unavailable);
  }
  if (!response.ok) {
    let data: unknown;
    try {
      data = parse(await response.text());
    } catch {
      throw new ApiError(0, unavailable);
    }
    throw new ApiError(response.status, isProblem(data) ? data : unavailable);
  }
  return response;
}

function parse(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return undefined;
  }
}

function isProblem(data: unknown): data is Problem {
  return (
    typeof data === "object" &&
    data !== null &&
    "code" in data &&
    "detail" in data
  );
}
