import { expect, test } from "vitest";
import { slugDoCaminho } from "./App";

test("o caminho do link público é o slug da arena", () => {
  expect(slugDoCaminho("/")).toBeNull();
  expect(slugDoCaminho("/arena-demo")).toBe("arena-demo");
  expect(slugDoCaminho("/arena-demo/")).toBe("arena-demo");
});
