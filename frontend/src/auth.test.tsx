import { render, screen } from "@testing-library/react";
import { describe, it, expect } from "vitest";
import { ErrorBox, Notice } from "./App";
describe("Accessible feedback", () => {
  it("announces errors", () => {
    render(<ErrorBox error={new Error("This link has expired")} />);
    expect(screen.getByRole("alert")).toHaveTextContent("expired");
  });
  it("announces success", () => {
    render(<Notice>Check your inbox</Notice>);
    expect(screen.getByRole("status")).toHaveTextContent("inbox");
  });
});
