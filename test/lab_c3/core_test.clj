(ns lab-c3.core-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [lab-c3.core :refer [parallel-filter]]))

(deftest filters-finite-input
  (let [input [8 5 2 8 4 7 6 1 4 9 2]]
    (doseq [[block-size parallelism] [[1 1] [2 3] [5 2] [20 4]]]
      (is (= (filter even? input)
             (parallel-filter even? input block-size parallelism)))))
  (is (= [nil false 0] (parallel-filter (constantly true) [nil false 0] 2 2)))
  (is (empty? (parallel-filter even? [])))
  (is (empty? (parallel-filter even? nil))))

(deftest skips-blocks-without-matches
  (is (= [10001] (parallel-filter #(= 10001 %) (range 10002) 23 3)))
  (is (empty? (parallel-filter neg? (range 10000) 23 3))))

(deftest filters-infinite-input
  (is (= (take 100 (filter #(zero? (mod % 7)) (range)))
         (take 100 (parallel-filter #(zero? (mod % 7)) (range) 4 2)))))

(deftest reads-input-on-demand
  (let [reads (atom 0)
        calls (atom 0)
        input (repeatedly #(swap! reads inc))
        pred (fn [_] (swap! calls inc) true)
        matches (parallel-filter pred input 4 2)]
    (is (zero? @reads))
    (is (zero? @calls))
    (is (= 1 (first matches)))
    ;; partition-all can realize one element of the next block
    (is (<= 4 @reads 9))
    (is (<= 4 @calls 8))))

(deftest processes-blocks-in-parallel
  (let [first-started (promise)
        second-started (promise)
        release-first (promise)
        pred (fn [n]
               (case n
                 0 (do (deliver first-started true) @release-first)
                 2 (deliver second-started true)
                 nil)
               (even? n))
        matches (future (vec (parallel-filter pred (range 4) 2 2)))]
    (try
      (is (true? (deref first-started 5000 false)))
      (is (true? (deref second-started 5000 false)))
      (finally (deliver release-first true)))
    (is (= [0 2] (deref matches 5000 ::timeout)))))

(deftest rejects-invalid-block-settings
  (doseq [[block-size parallelism] [[0 1] [1 0] [-1 2] [1 1.5]]]
    (is (thrown? IllegalArgumentException
                 (parallel-filter even? [] block-size parallelism)))))

(defn -main [& _]
  (let [{:keys [fail error]} (try
                              (run-tests 'lab-c3.core-test)
                              (finally (shutdown-agents)))]
    (when (pos? (+ fail error))
      (System/exit 1))))
