(ns lab-c5.core-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [lab-c5.core :refer [livelock-demo simulate]]))

(deftest both-parities-finish-with-the-expected-fork-counts
  (doseq [philosophers [2 4 5]]
    (let [{:keys [meals-by-philosopher fork-uses transactions
                  transaction-starts transaction-restarts]}
          (simulate philosophers 0 1 8)]
      (is (= (repeat philosophers 8) meals-by-philosopher))
      (is (= (repeat philosophers 16) fork-uses))
      (is (<= (* 2 philosophers 8) transactions))
      (is (<= 0 transaction-restarts))
      (is (= (- transaction-starts transactions) transaction-restarts)))))

(deftest left-first-reservations-can-keep-repeating-without-meals
  (let [{:keys [meals-by-philosopher fork-uses transactions]}
        (livelock-demo 5 4)]
    (is (= [0 0 0 0 0] meals-by-philosopher fork-uses))
    (is (= (* 5 4 3) transactions))))

(defn -main [& _]
  (let [{:keys [fail error]} (try
                              (run-tests 'lab-c5.core-test)
                              (finally (shutdown-agents)))]
    (when (pos? (+ fail error))
      (System/exit 1))))
