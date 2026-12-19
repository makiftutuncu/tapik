// Calls generated clients against the specification's HTTP server and asserts the decoded responses.
// The server selects each reply by the X-Scenario header; the specification asserts the recorded requests.
import assert from "node:assert/strict";
import { FetchBooksClient, FetchTsEdgesClient, UnexpectedResponseError } from "./generated/index.js";
import {
  FetchTsNamesClient,
  UnexpectedResponseError as NamesUnexpectedResponseError,
} from "./generated-names/index.js";

const baseUrl = process.argv[2];
assert.ok(baseUrl !== undefined, "base URL argument is required");

const books = new FetchBooksClient({
  baseUrl: `${baseUrl}/api/v1/?tenant=t%201`,
  headers: async () => ({ Authorization: "Bearer token" }),
});
const edges = new FetchTsEdgesClient({ baseUrl, init: { cache: "no-store" } });
const names = new FetchTsNamesClient({ baseUrl });

function scenario(name: string): RequestInit {
  return { headers: { "X-Scenario": name } };
}

async function rejects(
  call: Promise<unknown>,
  endpointId: string,
  status: number,
  reason: string,
  errorClass: typeof UnexpectedResponseError = UnexpectedResponseError,
): Promise<void> {
  await assert.rejects(call, (error: unknown) => {
    assert.ok(error instanceof errorClass);
    assert.equal(error.endpointId, endpointId);
    assert.equal(error.status, status);
    assert.match(error.message, new RegExp(reason));
    return true;
  });
}

const scenarios: Record<string, () => Promise<void>> = {
  async "books-list"() {
    const response = await books.list({ xRequestId: "r1", authorId: ["a 1", "b/2"] }, scenario("books-list"));
    assert.deepEqual(response, {
      kind: "Ok",
      status: 200,
      body: [{ id: "b1", title: "Kotlin", authors: [{ id: "a1", name: "Ada" }] }],
    });
  },
  async "books-get-not-found"() {
    const response = await books.get({ bookId: "x y", xRequestId: "r2" }, scenario("books-get-not-found"));
    assert.deepEqual(response, { kind: "NotFound", status: 404 });
  },
  async "books-create"() {
    const response = await books.create(
      { xRequestId: "r3", body: { title: "New", authorIds: ["a1"] } },
      scenario("books-create"),
    );
    assert.deepEqual(response, {
      kind: "Created",
      status: 201,
      body: { id: "b2", title: "New", authors: [] },
      headers: { location: "/books/b2" },
    });
  },
  async "books-create-without-location"() {
    await rejects(
      books.create({ xRequestId: "r4", body: { title: "New", authorIds: [] } }, scenario("books-create-without-location")),
      "Books.create",
      201,
      "header Location is missing",
    );
  },
  async "books-get-unexpected-status"() {
    await rejects(books.get({ bookId: "b1", xRequestId: "r5" }, scenario("books-get-unexpected-status")), "Books.get", 500, "status 500");
  },
  async "books-get-unexpected-media-type"() {
    await rejects(
      books.get({ bookId: "b1", xRequestId: "r6" }, scenario("books-get-unexpected-media-type")),
      "Books.get",
      200,
      "media type text/html",
    );
  },
  async "edges-search"() {
    const response = await edges.search({ path: ["a", "b c/d"] }, scenario("edges-search"));
    assert.deepEqual(response, {
      kind: "Ok",
      status: 200,
      body: "found",
      headers: { xCount: 3, xTrace: undefined, xMode: "SLOW" },
    });
  },
  async "edges-search-explicit"() {
    const response = await edges.search(
      { path: [], exact: true, tag: [], xMode: "SLOW" },
      { headers: { "X-Scenario": "edges-search-explicit", "X-Mode": "FAST" } },
    );
    assert.equal(response.kind, "Ok");
    if (response.kind === "Ok") assert.deepEqual(response.headers, { xCount: 0, xTrace: "t-1", xMode: "FAST" });
  },
  async "edges-search-conflict"() {
    const response = await edges.search({ path: ["x"] }, scenario("edges-search-conflict"));
    assert.deepEqual(response, {
      kind: "BadRequestOrConflict",
      status: 409,
      body: { title: "Busy", status: 409 },
    });
  },
  async "edges-search-server-error"() {
    const response = await edges.search({ path: ["x"] }, scenario("edges-search-server-error"));
    assert.deepEqual(response, { kind: "Status500To599", status: 503 });
  },
  async "edges-search-invalid-header"() {
    await rejects(
      edges.search({ path: ["x"] }, scenario("edges-search-invalid-header")),
      "TsEdges.search",
      200,
      "X-Count 'many' is not an integer",
    );
  },
  async "edges-search-fractional-header"() {
    await rejects(
      edges.search({ path: ["x"] }, scenario("edges-search-fractional-header")),
      "TsEdges.search",
      200,
      "X-Count '3.5' is not an integer",
    );
  },
  async "edges-upload-alternative"() {
    const response = await edges.upload(
      {
        id: 7,
        contentType: "application/vnd.edge+json",
        body: { name: "item", mode: "FAST", labels: { a: 1 }, figures: [{ type: "circle", radius: 2 }] },
      },
      scenario("edges-upload-alternative"),
    );
    assert.deepEqual(response, { kind: "Ok", status: 200, body: 42 });
  },
  async "edges-upload-empty"() {
    const response = await edges.upload({ id: 8 }, scenario("edges-upload-empty"));
    assert.deepEqual(response, { kind: "Ok", status: 200, body: undefined });
  },
  async "edges-upload-accepted"() {
    const response = await edges.upload({ id: 9 }, scenario("edges-upload-accepted"));
    assert.deepEqual(response, { kind: "Accepted", status: 202 });
  },
  async "edges-upload-wrong-fixed-header"() {
    await rejects(
      edges.upload({ id: 9 }, scenario("edges-upload-wrong-fixed-header")),
      "TsEdges.upload",
      202,
      "header X-Async must be 'true', but was 'false'",
    );
  },
  async "edges-ping"() {
    assert.deepEqual(await edges.ping(scenario("edges-ping")), { kind: "NoContent", status: 204 });
  },
  async "edges-flags"() {
    assert.deepEqual(await edges.flags(undefined, scenario("edges-flags")), { kind: "Ok", status: 200, body: true });
  },
  async "names-options"() {
    const response = await names.options({ path: ["a b", "c"] }, scenario("names-options"));
    assert.deepEqual(response, { kind: "Ok", status: 200, body: 12 });
  },
  async "names-options-fractional"() {
    await rejects(
      names.options({ path: [] }, scenario("names-options-fractional")),
      "TsNames.options",
      200,
      "'2.5' is not an integer",
      NamesUnexpectedResponseError,
    );
  },
  async "names-constructor"() {
    assert.deepEqual(await names.constructor(scenario("names-constructor")), { kind: "NoContent", status: 204 });
  },
  async "edges-abort"() {
    const controller = new AbortController();
    controller.abort();
    await assert.rejects(edges.ping({ signal: controller.signal }), (error: unknown) => {
      assert.ok(error instanceof Error);
      assert.equal(error.name, "AbortError");
      return true;
    });
  },
};

for (const [name, run] of Object.entries(scenarios)) {
  try {
    await run();
  } catch (error) {
    console.error(`Scenario ${name} failed`);
    throw error;
  }
}
console.log(`passed ${Object.keys(scenarios).length} scenarios`);
