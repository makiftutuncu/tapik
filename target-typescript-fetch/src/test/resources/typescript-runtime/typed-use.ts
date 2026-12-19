// Uses generated clients the way a frontend would; type-checked with strict settings and DOM types only.
import { FetchBooksClient, FetchTsEdgesClient, UnexpectedResponseError } from "./generated/index.js";
import type { Book, BooksClient, BooksGetResponse, Item, TsEdgesClient } from "./generated/index.js";
import { FetchTsNamesClient } from "./generated-names/index.js";
import type {
  TsNamesClient,
  TsNamesConstructorResponse,
  TsNamesOptionsResponse,
} from "./generated-names/index.js";

// tag::client[]
const books: BooksClient = new FetchBooksClient({
  baseUrl: new URL("https://example.test/api/"),
  fetch: (input, init) => fetch(input, init),
  headers: async () => new Headers({ Authorization: "Bearer token" }),
  init: { credentials: "include" },
});
// end::client[]
const edges: TsEdgesClient = new FetchTsEdgesClient({ baseUrl: "https://example.test" });

// tag::call[]
export async function title(bookId: string): Promise<string | undefined> {
  const response: BooksGetResponse = await books.get({ bookId, xRequestId: crypto.randomUUID() });
  switch (response.kind) {
    case "Ok": {
      const book: Book = response.body;
      return book.title;
    }
    case "NotFound":
      return undefined;
  }
}
// end::call[]

export async function upload(item: Item, signal: AbortSignal): Promise<number | Item | undefined> {
  await edges.ping({ signal });
  await edges.flags();
  const search = await edges.search({ path: ["a"], tag: ["x"], xMode: "SLOW" });
  if (search.kind === "Ok") return search.headers.xCount;
  if (search.kind === "BadRequestOrConflict") return search.body.status;
  const response = await edges.upload({ id: 1, body: item, contentType: "application/vnd.edge+json" });
  return response.kind === "Ok" ? response.body : response.status;
}

// tag::error[]
export function serverFailure(error: unknown): boolean {
  return error instanceof UnexpectedResponseError && error.status >= 500 && error.endpointId.startsWith("Books.");
}
// end::error[]

export async function build(names: TsNamesClient): Promise<number> {
  const built: TsNamesConstructorResponse = await names.constructor();
  const read: TsNamesOptionsResponse = await names.options({ path: ["a", "b"] });
  return built.status + (read.kind === "Ok" ? read.body : 0);
}

export const names: TsNamesClient = new FetchTsNamesClient({ baseUrl: "https://example.test" });
