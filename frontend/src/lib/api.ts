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
  body?: unknown;
  signal?: AbortSignal;
};

export async function api<T = void>(
  path: string,
  { method = "GET", body, signal }: RequestOptions = {},
): Promise<T> {
  let response: Response;
  let text: string;
  try {
    response = await fetch(`/api/v1${path}`, {
      method,
      signal,
      cache: "no-store",
      headers:
        body === undefined ? undefined : { "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    text = await response.text();
  } catch {
    throw new ApiError(0, unavailable);
  }

  // Um proxy no caminho pode responder com HTML, por exemplo, com a API fora do ar.
  const data = parse(text);
  if (!response.ok) {
    throw new ApiError(response.status, isProblem(data) ? data : unavailable);
  }
  if (text && data === undefined) {
    throw new ApiError(response.status, unavailable);
  }
  return data as T;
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
