module.exports = {
  preset: 'ts-jest',
  testEnvironment: "jsdom",
  // The suite is small and jsdom-heavy. Running every file in its own worker on
  // a constrained CI box made a few suites time out at startup; a single worker
  // is deterministic and still finishes in a few seconds.
  maxWorkers: 1,
  // Instrumented coverage runs are slower than a normal test run; the previous
  // 5 s default made a few DOM-heavy tests flap without revealing a product bug.
  testTimeout: 15000,
  roots: ["<rootDir>/src"],
  testMatch: [
    "**/__tests__/**/*.+(ts|tsx|js)",
    "**/?(*.)+(spec|test).+(ts|tsx|js)",
  ],
  globals: {
    'ts-jest': {
      useESM: true,
      tsconfig: {
        jsx: 'react-jsx',
        module: 'esnext',
      },
    },
  },
  transform: {
    "^.+\\.(ts|tsx)$": ["ts-jest", {
      useESM: true,
      tsconfig: {
        jsx: 'react-jsx',
        module: 'esnext',
      },
    }],
  },
  extensionsToTreatAsEsm: ['.ts', '.tsx'],
  automock: false,
  setupFilesAfterEnv: ["./setupTests.ts"],
  moduleNameMapper: {
    "^.+\\.(jpg|jpeg|png|gif|xml|eot|otf|webp|svg|ttf|woff|woff2|mp4|webm|wav|mp3|m4a|aac|oga)$":
      "<rootDir>/fileMock.js",
  },
  collectCoverageFrom: [
    "src/app/**/*.{ts,tsx}",
    "src/i18n/**/*.{ts,tsx}",
    "!src/**/*.d.ts",
    "!src/app/utils/mockJsdom.ts",
    "!src/app/utils/TestUtils.ts",
    "!src/app/utils/InputFields.ts",
  ],
  coverageReporters: ["text", "lcov", "json-summary"],
  coverageThreshold: {
    global: {
      statements: 65,
      branches: 40,
      functions: 50,
      lines: 65,
    },
  },
};
